"use strict";
const crypto = require("node:crypto");
const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { defineSecret } = require("firebase-functions/params");
const { getFirestore, Timestamp, FieldValue } = require("firebase-admin/firestore");
const { DAY_MS, periods, reportDays, validEvent, eligible, collectionAllowed,
  consentAllowed, contribution, sanitizeBucket } = require("./analytics-model");
const dedupSecret = defineSecret("PRODUCT_ANALYTICS_DEDUP_KEY");
const options = { enforceAppCheck: true };
const configRef = db => db.collection("productAnalyticsConfig").doc("collection");
const consentRef = (db, uid) => db.collection("productAnalyticsConsent").doc(uid);
function student(request) {
  if (!request.auth?.uid || !eligible(request.auth.token)) {
    throw new HttpsError("permission-denied", "Verified campus access required.");
  }
  return request.auth.uid;
}

// This is a separate, server-managed audience permission, not a client-writable user field.
async function viewer(db, request) {
  const uid = student(request);
  const token = request.auth.token;
  if (["laltesh@unilink.app", "admin@nl-lobby.app"].includes(token.email)) return;
  if (token.analyticsViewer === true && (await db.collection("users").doc(uid).get()).get("isAdmin") === true) return;
  throw new HttpsError("permission-denied", "Product analytics access required.");
}
const allowedStatus = (config, consent) => ({
  available: collectionAllowed(config) && consent?.adultEligible === true,
  optedIn: consentAllowed(config, consent),
  preferenceOn: consent?.optedIn === true
});

exports.productAnalyticsPreference = onCall(options, async request => {
  const uid = student(request);
  const db = getFirestore();
  const data = request.data ?? {};
  if (typeof data !== "object" || Array.isArray(data) ||
      Object.keys(data).some(key => key !== "optedIn") ||
      ("optedIn" in data && typeof data.optedIn !== "boolean")) {
    throw new HttpsError("invalid-argument", "Invalid preference.");
  }
  return db.runTransaction(async tx => {
    const [configSnap, consentSnap] = await tx.getAll(configRef(db), consentRef(db, uid));
    const config = configSnap.data(), consent = consentSnap.data();
    if (!("optedIn" in data)) return allowedStatus(config, consent);
    if (data.optedIn && (!collectionAllowed(config) || consent?.adultEligible !== true)) {
      throw new HttpsError("failed-precondition", "Optional measurement is unavailable.");
    }
    // Turning off is allowed even when eligibility is revoked or global collection is paused.
    if (!data.optedIn && !consentSnap.exists) return allowedStatus(config, consent);
    tx.set(consentRef(db, uid), { optedIn: data.optedIn, consentVersion: 1 }, { merge: true });
    return allowedStatus(config, { ...consent, optedIn: data.optedIn, consentVersion: 1 });
  });
});

exports.recordProductEvent = onCall({ ...options, secrets: [dedupSecret], maxInstances: 5 }, async request => {
  const uid = student(request);
  if (!validEvent(request.data)) throw new HttpsError("invalid-argument", "Unknown event.");
  const db = getFirestore(), now = Date.now(), { day, week } = periods(now);
  const secret = dedupSecret.value();
  if (!secret || secret.length < 32) throw new HttpsError("failed-precondition", "Measurement is not configured.");
  const hash = (kind, date) => crypto.createHmac("sha256", secret).update(JSON.stringify([kind, date, uid])).digest("hex");
  const dayKey = db.collection("productAnalyticsDedup").doc("d_" + hash("day", day));
  const weekKey = db.collection("productAnalyticsDedup").doc("w_" + hash("week", week));
  const dayAgg = db.collection("productAnalyticsDaily").doc(day);
  const weekAgg = db.collection("productAnalyticsWeekly").doc(week);
  const { event, id } = request.data;
  const expiry = days => Timestamp.fromMillis(now + days * DAY_MS);
  return db.runTransaction(async tx => {
    const [configSnap, consentSnap, daySnap, weekSnap] =
      await tx.getAll(configRef(db), consentRef(db, uid), dayKey, weekKey);
    if (!consentAllowed(configSnap.data(), consentSnap.data())) return { accepted: false, enabled: false };
    const next = contribution(daySnap.data(), weekSnap.data(), event, id);
    if (!next) return { accepted: false, enabled: true };
    const increment = FieldValue.increment;
    tx.set(dayKey, { ids: next.ids, events: next.dayEvents, expiresAt: expiry(2) });
    tx.set(weekKey, { events: next.weekEvents, expiresAt: expiry(8) });
    const add = (ref, first, firstFeature) => tx.set(ref, {
      participants: increment(first ? 1 : 0), events: increment(1),
      counts: { [event]: increment(1) }, unique: { [event]: increment(firstFeature ? 1 : 0) },
      expiresAt: expiry(35)
    }, { merge: true });
    add(dayAgg, next.firstDay, next.firstDayFeature);
    add(weekAgg, next.firstWeek, next.firstWeekFeature);
    return { accepted: true, enabled: true };
  });
});

exports.getProductAnalytics = onCall(options, async request => {
  const db = getFirestore();
  await viewer(db, request);
  const now = Date.now(), days = reportDays(now), week = periods(now).week;
  const previousWeek = periods(now - 7 * DAY_MS).week;
  const refs = [configRef(db), ...days.map(day => db.collection("productAnalyticsDaily").doc(day)),
    ...[week, previousWeek].map(key => db.collection("productAnalyticsWeekly").doc(key))];
  const [config, ...buckets] = await db.getAll(...refs);
  const daily = days.map((day, i) => sanitizeBucket(day, buckets[i].data()));
  const weekly = [week, previousWeek].map((key, i) => sanitizeBucket(key, buckets[days.length + i].data()));
  return { enabled: collectionAllowed(config.data()), daily, weekly, minimumGroup: 5, asOf: periods(now).day };
});
