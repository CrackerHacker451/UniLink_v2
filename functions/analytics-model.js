"use strict";

// Fixed taxonomy only. No labels, URL, resource IDs, text, location or client timestamps.
const EVENTS = Object.freeze([
  "app_open", "home_tab", "search_tab", "projects_tab", "messages_tab", "profile_open",
  "create_post_open", "ai_open", "project_detail_open", "create_team_open",
  "hackathons_open", "hackathon_filter", "hackathon_find_team", "hackathon_start_team",
  "hackathon_link_open", "team_publish_success", "project_filter", "squads_open",
  "clubs_open", "leaderboard_open", "live_stage_open", "arena_open", "doubts_open",
  "focus_open", "vault_open", "barter_open", "speedlink_open"
]);
const MIN_GROUP = 5;
const DAY_MS = 86_400_000;
const DAY_LIMIT = 100;
const offset = 330 * 60_000;
const dateKey = ms => new Date(ms).toISOString().slice(0, 10);
function periods(ms) {
  const local = new Date(ms + offset);
  const day = dateKey(local.getTime());
  const monday = Date.UTC(local.getUTCFullYear(), local.getUTCMonth(), local.getUTCDate()) -
    ((local.getUTCDay() + 6) % 7) * DAY_MS;
  return { day, week: dateKey(monday) };
}
function reportDays(ms, count = 14) {
  return Array.from({ length: count }, (_, i) => periods(ms - i * DAY_MS).day);
}
function validEvent(data) {
  return data && typeof data === "object" && !Array.isArray(data) &&
    Object.keys(data).length === 2 && EVENTS.includes(data.event) && typeof data.id === "string" &&
    /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(data.id);
}
function eligible(token) {
  return !!token && token.email_verified === true && typeof token.email === "string" &&
    token.email.length > 0 && token.nstEmail === token.email;
}
function collectionAllowed(config) {
  return config?.enabled === true && config?.retentionApproved === true;
}
function consentAllowed(config, consent) {
  return collectionAllowed(config) && consent?.adultEligible === true && consent?.optedIn === true &&
    consent?.consentVersion === 1;
}
function contribution(day, week, event, id) {
  const ids = Array.isArray(day?.ids) ? day.ids : [];
  if (ids.length >= DAY_LIMIT || ids.includes(id)) return null;
  const dayEvents = Array.isArray(day?.events) ? day.events : [];
  const weekEvents = Array.isArray(week?.events) ? week.events : [];
  return {
    ids: [...ids, id],
    dayEvents: [...new Set([...dayEvents, event])],
    weekEvents: [...new Set([...weekEvents, event])],
    firstDay: ids.length === 0,
    firstWeek: weekEvents.length === 0,
    firstDayFeature: !dayEvents.includes(event),
    firstWeekFeature: !weekEvents.includes(event)
  };
}
const validCount = n => Number.isSafeInteger(n) && n >= 0 ? n : 0;
function sanitizeBucket(key, data) {
  const participants = validCount(data?.participants);
  if (participants < MIN_GROUP) return { key, participants: null, events: null, features: [] };
  const features = EVENTS.flatMap(event => {
    const people = validCount(data?.unique?.[event]);
    const count = validCount(data?.counts?.[event]);
    return people >= MIN_GROUP && count >= people ? [{ event, people, count }] : [];
  });
  return { key, participants, events: features.reduce((sum, item) => sum + item.count, 0), features };
}
module.exports = { EVENTS, MIN_GROUP, DAY_MS, DAY_LIMIT, periods, reportDays, validEvent, eligible,
  collectionAllowed, consentAllowed, contribution, sanitizeBucket };
