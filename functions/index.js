"use strict";
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { buildPush, CHAT_TYPES } = require("./payload");

initializeApp();
exports.deliverNotification = onDocumentCreated(
  "users/{receiverUid}/notifications/{notificationId}", async (event) => {
    const record = event.data?.data();
    const { receiverUid, notificationId } = event.params;
    if (!record || record.isRead !== false || typeof record.senderId !== "string" ||
        !record.senderId || record.senderId === receiverUid) return;
    const db = getFirestore();
    const targetId = typeof record.targetId === "string" && record.targetId.length <= 1500 &&
      !record.targetId.includes("/") ? record.targetId : null;
    if (CHAT_TYPES.has(record.type)) {
      if (!targetId) return;
      const chat = (await db.collection("chats").doc(targetId).get()).data();
      if (!Array.isArray(chat?.participants) || !chat.participants.includes(receiverUid) ||
          !chat.participants.includes(record.senderId)) return;
    }
    let callAllowed = false;
    if (record.type === "video_call" && targetId) {
      const call = (await db.collection("calls").doc(targetId).get()).data();
      callAllowed = call?.callerId === record.senderId && call?.status === "active";
    }
    const registration = await db.collection("pushRegistrations").doc(receiverUid).get();
    const token = registration.data()?.token;
    const payload = buildPush({ receiverUid, notificationId, record, token, callAllowed });
    if (!payload) return;
    try {
      await getMessaging().send(payload);
    } catch (error) {
      if (error.code === "messaging/registration-token-not-registered" ||
          error.code === "messaging/invalid-registration-token") {
        await db.runTransaction(async (tx) => {
          const current = await tx.get(registration.ref);
          if (current.data()?.token === token) tx.delete(registration.ref);
        });
        return;
      }
      throw error;
    }
  }
);

const { onCall, HttpsError } = require("firebase-functions/v2/https");

exports.markHelpfulAnswer = onCall(async (request) => {
  const asker = request.auth?.uid;
  if (!asker || request.auth.token.email_verified !== true || !request.auth.token.email || request.auth.token.nstEmail !== request.auth.token.email) {
    throw new HttpsError("permission-denied", "A verified account is required.");
  }
  const { chatId, questionId, answerId } = request.data ?? {};
  const validId = (id) => typeof id === "string" && id.length > 0 && id.length <= 512 &&
    !id.includes("/") && id !== "." && id !== "..";
  if (![chatId, questionId, answerId].every(validId) || questionId === answerId) {
    throw new HttpsError("invalid-argument", "Select a reply to a chat question.");
  }

  const db = getFirestore();
  const chat = db.collection("chats").doc(chatId);
  const messages = chat.collection("messages");
  const receipt = chat.collection("helpfulRewards").doc(questionId);
  const day = new Date().toISOString().slice(0, 10);
  const quota = (uid) => db.collection("helpfulRewardDays").doc(uid).collection("days").doc(day);
  return db.runTransaction(async (tx) => {
    const [chatSnap, question, answer] = await tx.getAll(
      chat, messages.doc(questionId), messages.doc(answerId),
      { fieldMask: ["participants", "senderId", "type", "replyToId", "helpfulEligible"] }
    );
    const members = chatSnap.get("participants");
    const recipient = answer.get("senderId");
    if (!Array.isArray(members) || !members.includes(asker) ||
        question.get("senderId") !== asker || question.get("type") !== "doubt" ||
        question.get("helpfulEligible") !== true || answer.get("type") !== "text" ||
        answer.get("replyToId") !== questionId || !validId(recipient) ||
        recipient === asker || !members.includes(recipient)) {
      throw new HttpsError("permission-denied", "Only the question author can reward another member’s reply.");
    }

    const senderDay = quota(asker);
    const recipientDay = quota(recipient);
    const wallet = db.collection("users").doc(recipient);
    const [existing, sent, received, user] = await tx.getAll(receipt, senderDay, recipientDay, wallet);
    if (existing.exists) throw new HttpsError("already-exists", "This question already has a rewarded answer.");
    const sentCount = sent.get("sent") ?? 0;
    const receivedCount = received.get("received") ?? 0;
    if (sentCount >= 3 || receivedCount >= 3) {
      throw new HttpsError("resource-exhausted", "Daily Helpful Answer limit reached.");
    }
    const balance = user.get("uniCoins");
    if (!user.exists || !Number.isSafeInteger(balance) || balance < 0 || balance > 4995) {
      throw new HttpsError("failed-precondition", "The recipient’s wallet cannot accept this reward.");
    }
    tx.create(receipt, { questionId, answerId, asker, recipient, coins: 5, awardedAt: new Date() });
    tx.set(senderDay, { sent: sentCount + 1 }, { merge: true });
    tx.set(recipientDay, { received: receivedCount + 1 }, { merge: true });
    tx.update(wallet, { uniCoins: balance + 5 });
    return { coins: 5 };
  });
});

const { beforeUserCreated, beforeUserSignedIn } = require('firebase-functions/v2/identity');
const { enrolled } = require('./enrollment');
async function checkStudent(event) {
  if (!await enrolled(event.data, getFirestore())) {
    throw new HttpsError('permission-denied', 'Use a verified student account on the Newton roster.');
  }
}
exports.checkStudentRegistration = beforeUserCreated(checkStudent);
exports.checkStudentLogin = beforeUserSignedIn(async event => {
  await checkStudent(event);
  return { sessionClaims: { nstEmail: event.data.email } };
});
