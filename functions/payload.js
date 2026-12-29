"use strict";
const CHAT_TYPES = new Set(["chat", "duel", "token"]);
function buildPush({ receiverUid, notificationId, record, token, call, now = Date.now() }) {
  if (!record || record.isRead !== false || typeof record.senderId !== "string" ||
      !record.senderId || record.senderId === receiverUid ||
      typeof token !== "string" || !token) return null;
  const isCall = record.type === "video_call";
  const started = call?.createdAt?.toMillis?.();
  if (isCall && (!record.targetId || call?.callerId !== record.senderId ||
      call?.calleeId !== receiverUid || call?.status !== "active" || !call?.offer?.description ||
      call.answer || !Number.isFinite(started) || started > now + 5000 || now - started >= 60000)) return null;
  const data = {
    recipientUid: receiverUid, notificationId,
    type: isCall ? "video_call" : "activity", title: "UniLink",
    body: isCall ? "Incoming campus video call" :
      CHAT_TYPES.has(record.type) ? "You have new chat activity." : "You have new campus activity."
  };
  if (isCall) {
    data.senderId = record.senderId;
    data.targetId = record.targetId;
    data.callCreatedAt = String(started);
  }
  return { token, data, android: { priority: "high", ttl: isCall ? Math.min(60000, started + 60000 - now) : 3600000 } };
}
module.exports = { buildPush, CHAT_TYPES };
