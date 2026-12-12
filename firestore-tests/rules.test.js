// Viewit 보안 규칙 테스트 (6.4). Firebase 에뮬레이터 안에서만 돈다. 실행: firestore-tests 폴더에서 npm test
// 사람: alice(평가 작성자), bob(다른 로그인 사용자), 로그인 안 한 사람
const { test, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');
const path = require('node:path');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-viewit',
    firestore: { rules: fs.readFileSync(path.join(__dirname, '..', 'firestore.rules'), 'utf8') },
    storage: { rules: fs.readFileSync(path.join(__dirname, '..', 'storage.rules'), 'utf8') },
  });
});

after(async () => {
  await env.cleanup();
});

// 매 테스트 전에 같은 데이터로 시작한다 (규칙을 끄고 넣음)
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.doc('users/alice').set({ username: 'alice', displayName: '앨리스' });
    await db.doc('users/bob').set({ username: 'bob', displayName: '밥' });
    await db.doc('users/alice/watchLater/v1').set({ createdAt: 1 });
    await db.doc('usernames/alice').set({ uid: 'alice' });
    await db.doc('ratings/alice_v1').set({
      userId: 'alice', videoId: 'v1', categoryId: '10', score: 4, comment: '좋아요',
      visibility: 'public', likeCount: 0, commentCount: 0,
    });
    await db.doc('ratings/alice_v2').set({
      userId: 'alice', videoId: 'v2', categoryId: '10', score: 2, comment: '',
      visibility: 'private', likeCount: 0, commentCount: 0,
    });
    await db.doc('ratings/alice_v1/comments/c1').set({ userId: 'alice', content: '첫 댓글', likeCount: 0 });
    await db.doc('ratings/alice_v2/comments/c2').set({ userId: 'alice', content: '비공개 평가 댓글', likeCount: 0 });
    await db.doc('videos/v1').set({ title: '영상', ratingSum: 4 });
    await db.doc('follows/bob_alice').set({ followerId: 'bob', followingId: 'alice' });
    await db.doc('categories/10').set({ name: '음악' });
  });
});

const alice = () => env.authenticatedContext('alice').firestore();
const bob = () => env.authenticatedContext('bob').firestore();
const guest = () => env.unauthenticatedContext().firestore();

// ---------- users ----------

test('users: 로그인한 사람은 다른 사람 프로필을 읽는다', async () => {
  await assertSucceeds(bob().doc('users/alice').get());
});

test('users: 로그인 안 하면 프로필을 못 읽는다', async () => {
  await assertFails(guest().doc('users/alice').get());
});

test('users: 본인 프로필은 고칠 수 있다 (bannerVideoId 포함)', async () => {
  await assertSucceeds(alice().doc('users/alice').update({ bannerVideoId: 'v1', displayName: '새 이름' }));
});

test('users: 남의 프로필은 못 고친다', async () => {
  await assertFails(bob().doc('users/alice').update({ bannerVideoId: 'v9' }));
});

test('users: 하위 컬렉션 쓰기는 본인만, 연동·확인 상태는 읽기도 본인만', async () => {
  await assertSucceeds(alice().doc('users/alice/watchLater/v2').set({ createdAt: 2 }));
  await assertFails(bob().doc('users/alice/watchLater/v2').set({ createdAt: 2 }));
  await assertFails(bob().doc('users/alice/ratingReadStates/bob').set({ lastCheckedAt: 1 }));
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc('users/alice/integrations/youtube').set({ connected: true });
  });
  await assertFails(bob().doc('users/alice/integrations/youtube').get());
});

test('관심 없음: 숨긴 동영상·채널은 본인만 저장·읽기·삭제한다', async () => {
  await assertSucceeds(alice().doc('users/alice/hiddenVideos/v9').set({ title: '영상', createdAt: 1 }));
  await assertSucceeds(alice().doc('users/alice/hiddenChannels/UC9').set({ title: '채널', createdAt: 1 }));
  await assertFails(bob().doc('users/alice/hiddenVideos/v9').get());
  await assertFails(bob().doc('users/alice/hiddenChannels/UC8').set({ title: '가짜' }));
  await assertSucceeds(alice().doc('users/alice/hiddenChannels/UC9').delete());
});

test('fcmTokens: 알림 토큰은 본인만 저장·읽기·삭제한다', async () => {
  await assertSucceeds(alice().doc('users/alice/fcmTokens/tokenA').set({ platform: 'android', updatedAt: 1 }));
  await assertFails(bob().doc('users/alice/fcmTokens/tokenA').get());
  await assertFails(bob().doc('users/alice/fcmTokens/tokenB').set({ platform: 'android' }));
  await assertSucceeds(alice().doc('users/alice/fcmTokens/tokenA').delete());
});

// ---------- 내 활동 (6.3): 컬렉션 그룹으로 내 댓글·좋아요 ----------

test('내 활동: 내 댓글은 컬렉션 그룹으로 읽고, 남의 댓글은 못 읽는다', async () => {
  await assertSucceeds(alice().collectionGroup('comments').where('userId', '==', 'alice').get());
  await assertFails(bob().collectionGroup('comments').where('userId', '==', 'alice').get());
});

test('내 활동: userId를 넣은 내 좋아요를 컬렉션 그룹으로 읽는다', async () => {
  await assertSucceeds(bob().doc('ratings/alice_v1/likes/bob').set({ createdAt: 1, userId: 'bob' }));
  await assertSucceeds(bob().collectionGroup('likes').where('userId', '==', 'bob').get());
  await assertFails(alice().collectionGroup('likes').where('userId', '==', 'bob').get());
});

// ---------- 공개 범위 (6.3) ----------

const setPrivacy = (data) => env.withSecurityRulesDisabled(async (ctx) => {
  await ctx.firestore().doc('users/alice/settings/privacy').set(data);
});

test('privacy: 본인만 정해진 값으로 저장하고, 누구나 읽는다', async () => {
  await assertSucceeds(alice().doc('users/alice/settings/privacy').set({ subscriptionVisibility: 'followers', updatedAt: 1 }));
  await assertFails(alice().doc('users/alice/settings/privacy').set({ watchLaterVisibility: 'friends' }));
  await assertFails(alice().doc('users/alice/settings/privacy').set({ email: 'a@b.c' }));
  await assertFails(bob().doc('users/alice/settings/privacy').set({ watchLaterVisibility: 'public' }));
  await assertSucceeds(bob().doc('users/alice/settings/privacy').get());
});

test('privacy: 탈퇴 정리 때 본인만 지운다 (6.4)', async () => {
  await setPrivacy({ watchLaterVisibility: 'private' });
  await assertFails(bob().doc('users/alice/settings/privacy').delete());
  await assertSucceeds(alice().doc('users/alice/settings/privacy').delete());
});

test('탈퇴 정리: 내 하위 문서·나를 팔로우한 문서·내 평가를 지운다 (6.4)', async () => {
  await assertSucceeds(alice().doc('users/alice/watchLater/v1').delete());
  await assertSucceeds(alice().doc('follows/bob_alice').delete());
  await assertSucceeds(alice().doc('ratings/alice_v1').delete());
  await assertSucceeds(alice().doc('ratings/alice_v2').delete());
});

test('보관함·최근 본 영상: 공개 범위와 관계없이 본인만 읽는다', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc('users/alice/watchHistory/v1').set({ lastWatchedAt: 1 });
  });
  await setPrivacy({ watchLaterVisibility: 'public', watchHistoryVisibility: 'public' });
  await assertFails(bob().doc('users/alice/watchLater/v1').get());
  await assertFails(bob().doc('users/alice/watchHistory/v1').get());
  await assertSucceeds(alice().doc('users/alice/watchLater/v1').get());
  await assertSucceeds(alice().doc('users/alice/watchHistory/v1').get());
});

const setSubscription = () => env.withSecurityRulesDisabled(async (ctx) => {
  await ctx.firestore().doc('users/alice/subscriptions/UC1').set({ title: '채널', order: 0 });
});

test('구독 채널: 본인만 올리고, 설정이 없으면 나만 보기라 다른 사람은 못 읽는다', async () => {
  await assertSucceeds(alice().doc('users/alice/subscriptions/UC1').set({ title: '채널', order: 0 }));
  await assertFails(bob().doc('users/alice/subscriptions/UC2').set({ title: '가짜', order: 0 }));
  await assertSucceeds(alice().collection('users/alice/subscriptions').orderBy('order').limit(200).get());
  await assertFails(bob().collection('users/alice/subscriptions').orderBy('order').limit(200).get());
  await setPrivacy({ updatedAt: 1 });   // 문서는 있는데 값이 없어도 나만 보기
  await assertFails(bob().doc('users/alice/subscriptions/UC1').get());
  await setPrivacy({ subscriptionVisibility: 'public' });
  await assertSucceeds(bob().collection('users/alice/subscriptions').orderBy('order').limit(200).get());
});

test('구독 채널: 나만 보기면 본인만, 팔로워만이면 팔로우한 사람만 읽는다', async () => {
  await setSubscription();
  await setPrivacy({ subscriptionVisibility: 'private' });
  await assertFails(bob().doc('users/alice/subscriptions/UC1').get());
  await assertSucceeds(alice().doc('users/alice/subscriptions/UC1').get());
  await setPrivacy({ subscriptionVisibility: 'followers' });
  await assertSucceeds(bob().doc('users/alice/subscriptions/UC1').get());   // bob은 alice를 팔로우함
  await assertFails(env.authenticatedContext('carol').firestore().doc('users/alice/subscriptions/UC1').get());
});

test('구독 채널: 나를 차단한 사람 것은 못 본다', async () => {
  await setSubscription();
  await setPrivacy({ subscriptionVisibility: 'public' });
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc('users/alice/blockedUsers/bob').set({ createdAt: 1 });
  });
  await assertFails(bob().doc('users/alice/subscriptions/UC1').get());
});

// ---------- usernames ----------

test('usernames: 본인 uid로 아이디를 예약한다', async () => {
  await assertSucceeds(bob().doc('usernames/bob_new').set({ uid: 'bob' }));
});

test('usernames: 남의 uid로 예약하거나 형식이 틀리면 막는다', async () => {
  await assertFails(bob().doc('usernames/carol').set({ uid: 'alice' }));
  await assertFails(bob().doc('usernames/AB').set({ uid: 'bob' }));
});

test('usernames: 본인 아이디만 지운다', async () => {
  await assertFails(bob().doc('usernames/alice').delete());
  await assertSucceeds(alice().doc('usernames/alice').delete());
});

// ---------- follows ----------

test('follows: 내가 상대를 팔로우하는 문서만 만든다', async () => {
  await assertSucceeds(bob().doc('follows/bob_carol').set({ followerId: 'bob', followingId: 'carol', createdAt: 1 }));
});

test('follows: 남 대신 팔로우·자기 자신 팔로우·ID 불일치는 막는다', async () => {
  await assertFails(bob().doc('follows/alice_carol').set({ followerId: 'alice', followingId: 'carol' }));
  await assertFails(bob().doc('follows/bob_bob').set({ followerId: 'bob', followingId: 'bob' }));
  await assertFails(bob().doc('follows/bob_x').set({ followerId: 'bob', followingId: 'carol' }));
});

test('follows: 언팔로우는 팔로우한 본인, 팔로우 끊기는 팔로우당한 사람도 (6.3 차단)', async () => {
  await assertSucceeds(alice().doc('follows/bob_alice').delete());
});

test('follows: 관계없는 사람은 팔로우를 못 지운다', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc('follows/alice_carol').set({ followerId: 'alice', followingId: 'carol' });
  });
  await assertFails(bob().doc('follows/alice_carol').delete());
  await assertSucceeds(alice().doc('follows/alice_carol').delete());
});

// ---------- blockedUsers (6.3) ----------

test('blockedUsers: 본인 차단 목록만 만들고 읽는다', async () => {
  await assertSucceeds(alice().doc('users/alice/blockedUsers/bob').set({ createdAt: 1 }));
  await assertSucceeds(alice().doc('users/alice/blockedUsers/bob').get());
  await assertFails(bob().doc('users/alice/blockedUsers/bob').get());
  await assertFails(bob().doc('users/alice/blockedUsers/carol').set({ createdAt: 1 }));
});

test('blockedUsers: 나를 차단한 사람은 팔로우할 수 없다', async () => {
  await env.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().doc('users/carol/blockedUsers/bob').set({ createdAt: 1 });
  });
  await assertFails(bob().doc('follows/bob_carol').set({ followerId: 'bob', followingId: 'carol', createdAt: 1 }));
  // 내가 차단한 쪽이어도 규칙은 막지 않는다 (앱 화면에서 팔로우 버튼을 숨김)
  await assertSucceeds(env.authenticatedContext('carol').firestore()
    .doc('follows/carol_bob').set({ followerId: 'carol', followingId: 'bob', createdAt: 1 }));
});

// ---------- ratings ----------

test('ratings: 본인 평가를 만든다 (별점 0.5~5.0 0.1단위, 세부 기준 0.5단위, 공개 범위 2가지)', async () => {
  await assertSucceeds(bob().doc('ratings/bob_v1').set({
    userId: 'bob', videoId: 'v1', categoryId: '10', score: 4.2,
    criteria: { c1: 4.5, c2: 3.0, c3: 5.0 },
    comment: '', visibility: 'public', likeCount: 0, commentCount: 0,
  }));
});

test('ratings: 별점 범위 밖·세부 기준 오류·남 이름·ID 불일치·숫자 미리 채우기는 막는다', async () => {
  const base = { userId: 'bob', videoId: 'v1', categoryId: '10', comment: '', visibility: 'public', likeCount: 0, commentCount: 0 };
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 6 }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 0 }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 0.4 }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 3.67 }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 4.0, criteria: { c1: 4.2, c2: 4.0, c3: 4.0 } }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 4.0, criteria: { c1: 4.0, c2: 4.0 } }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 3, visibility: 'friends' }));
  await assertFails(bob().doc('ratings/alice_v3').set({ ...base, score: 3, userId: 'alice', videoId: 'v3' }));
  await assertFails(bob().doc('ratings/bob_v9').set({ ...base, score: 3 }));
  await assertFails(bob().doc('ratings/bob_v1').set({ ...base, score: 3, likeCount: 99 }));
});

test('ratings: 공개 평가는 누구나, 비공개 평가는 작성자만 읽는다', async () => {
  await assertSucceeds(bob().doc('ratings/alice_v1').get());
  await assertFails(bob().doc('ratings/alice_v2').get());
  await assertSucceeds(alice().doc('ratings/alice_v2').get());
});

test('ratings: 아직 없는 내 평가 문서는 "없음"으로 읽힌다 (영상 상세의 내 평가 불러오기)', async () => {
  const snap = await assertSucceeds(bob().doc('ratings/bob_v1').get());
  if (snap.exists) throw new Error('should not exist');
  await assertFails(guest().doc('ratings/bob_v1').get());
});

test('ratings: 다른 사람 평가는 공개 조건을 넣어 조회해야 한다', async () => {
  await assertSucceeds(bob().collection('ratings').where('userId', '==', 'alice').where('visibility', '==', 'public').get());
  await assertFails(bob().collection('ratings').where('userId', '==', 'alice').get());
  await assertSucceeds(alice().collection('ratings').where('userId', '==', 'alice').get());
  await assertSucceeds(bob().collection('ratings').where('videoId', '==', 'v1').where('visibility', '==', 'public').get());
});

test('ratings: 작성자는 별점·세부 기준·한줄평·공개 범위를 고친다', async () => {
  await assertSucceeds(alice().doc('ratings/alice_v1').update({
    score: 4.7, criteria: { c1: 5.0, c2: 4.5, c3: 4.5 },
    comment: '최고', visibility: 'private', updatedAt: 1,
  }));
});

test('ratings: 남의 평가 내용은 못 고친다', async () => {
  await assertFails(bob().doc('ratings/alice_v1').update({ score: 1 }));
  await assertFails(bob().doc('ratings/alice_v1').update({ likeCount: 1, score: 1 }));
});

test('ratings: 누구나 공개 평가의 좋아요·댓글 수만 1씩 바꾼다', async () => {
  await assertSucceeds(bob().doc('ratings/alice_v1').update({ likeCount: 1 }));
  await assertSucceeds(bob().doc('ratings/alice_v1').update({ commentCount: 1 }));
  await assertFails(bob().doc('ratings/alice_v1').update({ likeCount: 5 }));
  await assertFails(bob().doc('ratings/alice_v2').update({ likeCount: 1 }));
});

test('ratings: 작성자는 자기 평가에 좋아요할 수 있다', async () => {
  await assertSucceeds(alice().doc('ratings/alice_v1').update({ likeCount: 1 }));
});

test('ratings: 삭제는 작성자만', async () => {
  await assertFails(bob().doc('ratings/alice_v1').delete());
  await assertSucceeds(alice().doc('ratings/alice_v1').delete());
});

test('ratings/likes: 본인 uid 좋아요 문서만', async () => {
  await assertSucceeds(bob().doc('ratings/alice_v1/likes/bob').set({ createdAt: 1 }));
  await assertFails(bob().doc('ratings/alice_v1/likes/alice').set({ createdAt: 1 }));
  await assertSucceeds(bob().doc('ratings/alice_v1/likes/bob').delete());
});

// ---------- comments ----------

test('comments: 공개 평가에 본인 이름으로 댓글을 쓴다', async () => {
  await assertSucceeds(bob().collection('ratings/alice_v1/comments').add({
    ratingId: 'alice_v1', userId: 'bob', authorName: '밥', authorUsername: 'bob',
    parentId: null, targetUsername: null, content: '동의해요', likeCount: 0, createdAt: 1,
  }));
});

test('comments: 남 이름·빈 내용·비공개 평가에는 못 쓴다', async () => {
  await assertFails(bob().collection('ratings/alice_v1/comments').add({ userId: 'alice', content: '사칭', likeCount: 0 }));
  await assertFails(bob().collection('ratings/alice_v1/comments').add({ userId: 'bob', content: '', likeCount: 0 }));
  await assertFails(bob().collection('ratings/alice_v2/comments').add({ userId: 'bob', content: '안녕', likeCount: 0 }));
});

test('comments: 공개 평가 댓글은 읽고, 남의 비공개 평가 댓글은 못 읽는다', async () => {
  await assertSucceeds(bob().collection('ratings/alice_v1/comments').get());
  await assertFails(bob().collection('ratings/alice_v2/comments').get());
});

test('comments: 누구나 댓글 좋아요 수만 1씩, 내용 수정·남의 댓글 삭제는 막는다', async () => {
  await assertSucceeds(bob().doc('ratings/alice_v1/comments/c1').update({ likeCount: 1 }));
  await assertFails(bob().doc('ratings/alice_v1/comments/c1').update({ content: '바꿈' }));
  await assertFails(bob().doc('ratings/alice_v1/comments/c1').delete());
  await assertSucceeds(alice().doc('ratings/alice_v1/comments/c1').delete());
});

test('comments/likes: 본인 uid 댓글 좋아요 문서만', async () => {
  await assertSucceeds(bob().doc('ratings/alice_v1/comments/c1/likes/bob').set({ createdAt: 1 }));
  await assertFails(bob().doc('ratings/alice_v1/comments/c1/likes/alice').set({ createdAt: 1 }));
});

// ---------- videos ----------

test('videos: 로그인한 사람은 정해진 영상 정보·집계 필드만 쓴다', async () => {
  await assertSucceeds(bob().doc('videos/v2').set({
    title: '새 영상', channelId: 'c', channelTitle: '채널', thumbnailUrl: 'https://i.ytimg.com/x.jpg',
    categoryId: '10', durationSeconds: 100, publishedAt: 1, fetchedAt: 2,
  }));
  await assertSucceeds(bob().doc('videos/v1').set({
    publicRatingCount: 1, ratingSum: 5, ratingAverage: 5, ratingDistribution: { s5: 1 }, statsUpdatedAt: 3,
  }, { merge: true }));
});

test('videos: 정해지지 않은 필드·삭제·로그인 안 한 읽기는 막는다', async () => {
  await assertFails(bob().doc('videos/v3').set({ title: 'x', hacked: true }));
  await assertFails(bob().doc('videos/v1').update({ hacked: true }));
  await assertSucceeds(bob().doc('videos/v1').update({ vertical: true }));   // 쇼츠(세로 영상) 여부
  await assertFails(bob().doc('videos/v1').delete());
  await assertFails(guest().doc('videos/v1').get());
});

// ---------- categories ----------

test('categories: 읽기만 된다', async () => {
  await assertSucceeds(bob().doc('categories/10').get());
  await assertFails(bob().doc('categories/99').set({ name: '새 카테고리' }));
});

// ---------- 신고·숨김 (5.5) ----------

test('숨긴 리뷰·댓글: 본인만 저장·읽기·삭제한다', async () => {
  await assertSucceeds(bob().doc('users/bob/hiddenRatings/alice_v1').set({ ratingId: 'alice_v1', videoId: 'v1', authorId: 'alice', createdAt: 1 }));
  await assertSucceeds(bob().doc('users/bob/hiddenComments/alice_v1_c1').set({ ratingId: 'alice_v1', commentId: 'c1', authorId: 'alice', createdAt: 1 }));
  await assertFails(alice().doc('users/bob/hiddenRatings/alice_v1').get());
  await assertFails(alice().doc('users/bob/hiddenComments/alice_v1_c1').set({ ratingId: 'alice_v1' }));
  await assertSucceeds(bob().doc('users/bob/hiddenRatings/alice_v1').delete());
});

test('reports: 본인 이름으로 남의 리뷰·댓글을 신고하고, 중복 확인만 읽는다', async () => {
  const base = {
    reporterId: 'bob', targetType: 'rating', targetId: 'alice_v1',
    ratingId: 'alice_v1', videoId: 'v1', targetAuthorId: 'alice',
    reason: 'spam', detail: '광고성 리뷰', createdAt: 1,
  };
  await assertSucceeds(bob().doc('reports/bob_rating_alice_v1').get());   // 없는 문서 중복 확인
  await assertSucceeds(bob().doc('reports/bob_rating_alice_v1').set(base));
  await assertSucceeds(bob().doc('reports/bob_rating_alice_v1').get());
  await assertFails(alice().doc('reports/bob_rating_alice_v1').get());   // 다른 사람 신고 열람 금지
  await assertFails(bob().doc('reports/bob_rating_alice_v1').update({ reason: 'other' }));
  await assertFails(bob().doc('reports/bob_rating_alice_v1').delete());
  // 본인 글 신고·잘못된 사유·사칭 금지
  await assertFails(alice().doc('reports/alice_rating_alice_v1').set({ ...base, reporterId: 'alice', targetAuthorId: 'alice' }));
  await assertFails(bob().doc('reports/bob_rating_bad').set({ ...base, reason: 'invalid' }));
  await assertFails(bob().doc('reports/alice_rating_fake').set({ ...base, reporterId: 'alice' }));
});

// ---------- 정의되지 않은 경로 ----------

test('규칙에 없는 컬렉션은 막는다', async () => {
  await assertFails(bob().doc('secrets/x').set({ a: 1 }));
  await assertFails(bob().doc('secrets/x').get());
});

// ---------- Storage ----------

const jpeg = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 0x00, 0x10]);

test('storage: 본인 프로필 사진(이미지)만 올린다', async () => {
  const storage = env.authenticatedContext('alice').storage();
  await assertSucceeds(storage.ref('profileImages/alice.jpg').put(jpeg, { contentType: 'image/jpeg' }));
  await assertFails(storage.ref('profileImages/bob.jpg').put(jpeg, { contentType: 'image/jpeg' }));
  await assertFails(storage.ref('profileImages/alice.jpg').put(jpeg, { contentType: 'text/plain' }));
  await assertFails(storage.ref('other/alice.jpg').put(jpeg, { contentType: 'image/jpeg' }));
});

test('storage: 2MB 이상은 막는다', async () => {
  const storage = env.authenticatedContext('alice').storage();
  const big = new Uint8Array(2 * 1024 * 1024 + 1);
  await assertFails(storage.ref('profileImages/alice.jpg').put(big, { contentType: 'image/jpeg' }));
});

test('storage: 로그인 안 하면 올리지 못한다', async () => {
  const storage = env.unauthenticatedContext().storage();
  await assertFails(storage.ref('profileImages/alice.jpg').put(jpeg, { contentType: 'image/jpeg' }));
});
