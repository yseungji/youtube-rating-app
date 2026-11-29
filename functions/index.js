// Viewit 서버 함수: 내 평가에 좋아요·댓글이 달리면 평가 주인 폰으로 푸시 알림을 보낸다.
//
// - ratings/{ratingId}/likes/{uid} 문서가 새로 생기면  → "OO님이 내 평가를 좋아해요"
// - ratings/{ratingId}/comments/{commentId} 문서가 새로 생기면 → "OO님이 댓글을 남겼어요: 내용"
// - 받는 사람: 평가 주인의 users/{uid}/fcmTokens/{토큰} 전부 (앱이 켤 때 저장, PushTokenRepository)
// - 보내지 않는 경우: 내가 내 평가에 누른 것, 평가 주인이 차단한 사람이 누른 것, 토큰이 없을 때
// - 앱이 지운(폐기된) 토큰으로 보내다 실패하면 그 토큰 문서를 지운다
//
// 알림 모양은 앱이 정하도록 data만 보낸다 (ViewitMessagingService → ReactionNotifier).

const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { setGlobalOptions, logger } = require("firebase-functions/v2");
const admin = require("firebase-admin");

admin.initializeApp();
const db = admin.firestore();

// 함수가 도는 곳. Firestore 데이터베이스 위치와 같게 둔다 (콘솔 → Firestore → 데이터베이스 위치).
setGlobalOptions({ region: "asia-northeast3", maxInstances: 5 });

const MAX_BODY = 80; // 댓글 내용은 알림에 이만큼만

exports.notifyRatingLike = onDocumentCreated("ratings/{ratingId}/likes/{likerId}", async (event) => {
  const { ratingId, likerId } = event.params;
  await notifyRatingOwner({ ratingId, actorId: likerId, type: "like" });
});

exports.notifyRatingComment = onDocumentCreated("ratings/{ratingId}/comments/{commentId}", async (event) => {
  const comment = event.data && event.data.data();
  if (!comment) return;
  await notifyRatingOwner({
    ratingId: event.params.ratingId,
    actorId: comment.userId,
    type: "comment",
    text: comment.content,
  });
});

async function notifyRatingOwner({ ratingId, actorId, type, text }) {
  const ratingSnap = await db.doc(`ratings/${ratingId}`).get();
  if (!ratingSnap.exists) return;
  const rating = ratingSnap.data();
  const ownerId = rating.userId;
  if (!ownerId || !actorId || ownerId === actorId) return; // 내 평가에 내가 누른 건 알리지 않음

  const [blockedSnap, actorSnap, videoSnap, tokensSnap] = await Promise.all([
    db.doc(`users/${ownerId}/blockedUsers/${actorId}`).get(),
    db.doc(`users/${actorId}`).get(),
    rating.videoId ? db.doc(`videos/${rating.videoId}`).get() : Promise.resolve(null),
    db.collection(`users/${ownerId}/fcmTokens`).get(),
  ]);
  if (blockedSnap.exists || tokensSnap.empty) return;

  const actorName = (actorSnap.exists && actorSnap.get("displayName")) || "누군가";
  const videoTitle = (videoSnap && videoSnap.exists && videoSnap.get("title")) || "영상";
  let title;
  let body;
  if (type === "like") {
    title = `${actorName}님이 내 평가를 좋아해요`;
    body = videoTitle;
  } else {
    const content = String(text || "").trim();
    title = `${actorName}님이 내 평가에 댓글을 남겼어요`;
    body = content.length > MAX_BODY ? `${content.slice(0, MAX_BODY)}…` : content || videoTitle;
  }

  const tokens = tokensSnap.docs.map((doc) => doc.id);
  const response = await admin.messaging().sendEachForMulticast({
    tokens,
    data: {
      type,
      ratingId,
      videoId: rating.videoId || "",
      categoryId: rating.categoryId || "",
      title,
      body,
    },
    android: { priority: "high" }, // 앱이 꺼져 있어도 바로 깨워서 알림을 띄우게
  });

  // 폐기된 토큰 정리
  const stale = [];
  response.responses.forEach((res, i) => {
    const code = res.error && res.error.code;
    if (code === "messaging/registration-token-not-registered" || code === "messaging/invalid-registration-token") {
      stale.push(tokensSnap.docs[i].ref.delete());
    }
  });
  await Promise.all(stale);
  logger.info("reaction push", { type, ratingId, sent: response.successCount, failed: response.failureCount });
}
