# Viewit 서버 함수 (푸시 알림)

내 평가에 좋아요·댓글이 달리면 평가 주인 폰으로 알림을 보냅니다. 앱이 꺼져 있어도 옵니다.

| 함수 | 언제 | 알림 |
|---|---|---|
| `notifyRatingLike` | `ratings/{ratingId}/likes/{uid}` 생성 | "OO님이 내 평가를 좋아해요" + 영상 제목 |
| `notifyRatingComment` | `ratings/{ratingId}/comments/{commentId}` 생성 | "OO님이 내 평가에 댓글을 남겼어요" + 댓글 내용 |

- 받는 기기: 평가 주인의 `users/{uid}/fcmTokens/*` (앱이 켤 때 저장)
- 안 보내는 경우: 자기 평가에 자기가 누른 것, 평가 주인이 차단한 사람, 토큰 없음
- 알림을 누르면 그 영상 상세로 갑니다 (`ReactionNotifier`)

## 배포 (콘솔 관리자)

1. Firebase 콘솔에서 요금제를 **Blaze(종량제)**로 바꿉니다. 서버 함수는 Blaze에서만 배포됩니다.
   무료 사용량(호출 월 200만 번)이 있어서 과제 수준 사용은 0원이지만, 결제 계정 연결이 필요합니다.
2. `functions/index.js`의 `region`을 Firestore 데이터베이스 위치와 맞춥니다 (콘솔 → Firestore → 위치).
3. 터미널에서:

```
cd functions
npm install
cd ..
firebase deploy --only functions
```

4. 로그 보기: `firebase functions:log`

## 확인 방법

1. 계정 A 폰에서 앱을 한 번 켭니다 (알림 허용 → 토큰 저장).
2. 계정 B로 A의 평가에 좋아요나 댓글을 남깁니다.
3. A 폰에 알림이 오는지 봅니다 (A 앱이 꺼져 있어도).
