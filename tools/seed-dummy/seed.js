// Viewit 시연용 더미 데이터 만들기/지우기 (2026-12-07 김도엽)
//
// 앱에서는 남의 문서를 쓸 수 없어서(보안 규칙) 관리자 권한(firebase-admin)으로 쓴다. 앱 코드에는 들어가지 않는다.
// 사용법은 같은 폴더 README.md를 본다. 요약:
//   node seed.js --target <내 아이디>     더미 12명 만들기 (이미 있으면 지우고 다시 만듦)
//   node seed.js --delete                 더미 전부 지우기
//   node seed.js --delete-old-samples     예전에 앱 개발 화면(CloudFirestoreActivity)으로 만든 페이징·팔로잉 샘플 지우기
//
// 만드는 것
// - 사용자 12명 (uid "dummy-01" ~ "dummy-12", 아이디 "dummy_…") + usernames 문서
// - YouTube 14개 카테고리에서 고른 영상에 평가 15~30개씩 (공개 90%, 나만 보기 10%), 세부 기준 c1~c3와 한줄평
// - --target을 주면 그 사람이 공개로 평가한 영상을 더미 9명이 일치도 95%~40%로 같이 평가 → 피드 "취향 비슷한 사람" 카드
// - 더미끼리 팔로우, 좋아요, 댓글 (진짜 사용자 문서는 건드리지 않는다)
// - 건드린 영상의 공개 평가 집계(publicRatingCount·ratingSum·ratingAverage·ratingDistribution)를 다시 계산
//
// 지울 때는 더미가 쓴 평가(좋아요·댓글 포함), 더미의 좋아요·댓글, 팔로우, 아이디, 사용자 문서를 지우고 집계를 다시 계산한다.

const fs = require("fs");
const path = require("path");
const admin = require("firebase-admin");

// ---------- 설정 ----------

const DUMMY_PREFIX = "dummy-";
const DEFAULT_PROJECT = "viewit-ff617";
const REGION = "KR";

// 앱의 관심 주제와 같은 14개 카테고리
const CATEGORIES = {
  "1": "영화·애니메이션", "2": "자동차", "10": "음악", "15": "동물", "17": "스포츠",
  "19": "여행·이벤트", "20": "게임", "22": "인물·블로그", "23": "코미디", "24": "엔터테인먼트",
  "25": "뉴스·정치", "26": "노하우·스타일", "27": "교육", "28": "과학기술",
};
// 한국 인기 차트가 없는 카테고리는 검색으로 채운다 (search.list 1번 = 100유닛)
const SEARCH_FALLBACK = { "19": "여행 브이로그", "27": "공부 강의" };

// 더미 12명. similarity가 있으면 --target 사람의 평가를 그 일치도로 따라 한다
const PERSONAS = [
  { name: "영화보는 민지", username: "dummy_minji", intro: "주말마다 영화 리뷰 정주행", favs: ["1", "24", "23"], mood: 0.2, similarity: 0.95 },
  { name: "겜돌이 준호", username: "dummy_junho", intro: "게임 공략이랑 e스포츠", favs: ["20", "17", "28"], mood: 0.0, similarity: 0.9 },
  { name: "멍냥집사 하린", username: "dummy_harin", intro: "강아지 고양이 영상이면 다 좋아요", favs: ["15", "22", "19"], mood: 0.5, similarity: 0.85 },
  { name: "음악덕후 서준", username: "dummy_seojun", intro: "라이브 클립 수집가", favs: ["10", "24", "1"], mood: 0.3, similarity: 0.8 },
  { name: "차알못 탈출 도윤", username: "dummy_doyun", intro: "신차 리뷰 보는 게 취미", favs: ["2", "28", "17"], mood: -0.2, similarity: 0.75 },
  { name: "여행가 수아", username: "dummy_sua", intro: "다음 여행지는 영상으로 고른다", favs: ["19", "26", "22"], mood: 0.4, similarity: 0.7 },
  { name: "공부하는 지호", username: "dummy_jiho", intro: "강의 영상은 1.5배속", favs: ["27", "28", "25"], mood: -0.1, similarity: 0.6 },
  { name: "뉴스 챙겨보는 은우", username: "dummy_eunwoo", intro: "하루 요약은 영상으로", favs: ["25", "27", "22"], mood: -0.4, similarity: 0.5 },
  { name: "웃음사냥꾼 예린", username: "dummy_yerin", intro: "웃긴 거 추천 받아요", favs: ["23", "24", "20"], mood: 0.3, similarity: 0.4 },
  { name: "운동하는 태민", username: "dummy_taemin", intro: "하이라이트만 골라 봄", favs: ["17", "26", "15"], mood: 0.1, similarity: null },
  { name: "테크리뷰 시우", username: "dummy_siwoo", intro: "언박싱은 못 참지", favs: ["28", "2", "26"], mood: -0.3, similarity: null },
  { name: "꾸미기 좋아 채원", username: "dummy_chaewon", intro: "메이크업·인테리어 영상 모음", favs: ["26", "22", "10"], mood: 0.2, similarity: null },
];

const COMMENTS = {
  high: ["끝까지 집중해서 봤어요", "이건 저장각", "편집이 진짜 깔끔해요", "몇 번을 봐도 좋네요", "올해 본 것 중 최고", "설명이 귀에 쏙쏙 들어와요", "주변에 다 공유했어요"],
  mid: ["무난하게 볼 만해요", "중간이 조금 늘어져요", "기대만큼은 아니지만 괜찮아요", "한 번쯤 볼 만함", "썸네일보다는 평범해요", "정보는 좋은데 길이가 길어요"],
  low: ["제목이랑 내용이 좀 달라요", "광고가 너무 길어요", "아쉬웠어요", "끝까지 보기 힘들었어요", "음질이 아쉬워요"],
};
const REPLIES = ["저도 그렇게 느꼈어요", "공감합니다", "저는 조금 다르게 봤어요", "덕분에 봤어요!", "다음 편도 기대돼요", "이 채널 다른 영상도 좋아요"];

// ---------- 공통 ----------

function parseArgs(argv) {
  const args = { project: DEFAULT_PROJECT, target: null, delete: false, deleteOldSamples: false, seed: 20261207 };
  for (let i = 2; i < argv.length; i++) {
    const a = argv[i];
    if (a === "--delete") args.delete = true;
    else if (a === "--delete-old-samples") args.deleteOldSamples = true;
    else if (a === "--project") args.project = argv[++i];
    else if (a === "--target") args.target = argv[++i];
    else if (a === "--seed") args.seed = Number(argv[++i]);
    else throw new Error(`모르는 옵션: ${a}`);
  }
  return args;
}

// 같은 seed면 같은 결과가 나오는 난수 (mulberry32)
function makeRandom(seed) {
  let t = seed >>> 0;
  return () => {
    t += 0x6d2b79f5;
    let r = Math.imul(t ^ (t >>> 15), 1 | t);
    r ^= r + Math.imul(r ^ (r >>> 7), 61 | r);
    return ((r ^ (r >>> 14)) >>> 0) / 4294967296;
  };
}

const round1 = (x) => Math.round(x * 10) / 10;
const round05 = (x) => Math.round(x * 2) / 2;
const clamp = (x, lo, hi) => Math.min(hi, Math.max(lo, x));
const bucket = (s) => (s >= 5 ? 5 : s >= 4 ? 4 : s >= 3 ? 3 : s >= 2 ? 2 : 1);

function readApiKey() {
  if (process.env.YOUTUBE_API_KEY) return process.env.YOUTUBE_API_KEY;
  const file = path.join(__dirname, "..", "..", "local.properties");
  if (!fs.existsSync(file)) return null;
  const line = fs.readFileSync(file, "utf8").split(/\r?\n/).find((l) => l.startsWith("YOUTUBE_API_KEY="));
  return line ? line.slice("YOUTUBE_API_KEY=".length).trim() : null;
}

async function inChunks(items, size, fn) {
  for (let i = 0; i < items.length; i += size) {
    await fn(items.slice(i, i + size));
  }
}

// ---------- YouTube ----------

async function youtube(pathAndQuery, key) {
  const res = await fetch(`https://www.googleapis.com/youtube/v3/${pathAndQuery}&key=${encodeURIComponent(key)}`);
  const body = await res.json();
  if (!res.ok) {
    const err = new Error(body.error?.message || `HTTP ${res.status}`);
    err.status = res.status;
    throw err;
  }
  return body;
}

function isoDurationSeconds(iso) {
  const m = /^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$/.exec(iso || "");
  if (!m) return 0;
  return (Number(m[1] || 0) * 86400) + (Number(m[2] || 0) * 3600) + (Number(m[3] || 0) * 60) + Number(m[4] || 0);
}

function toVideo(item, fallbackCategory) {
  const s = item.snippet || {};
  const t = s.thumbnails || {};
  const thumb = (t.maxres || t.standard || t.high || t.medium || t.default || {}).url || "";
  const p = item.player || {};
  const v = {
    videoId: item.id,
    title: s.title || "",
    channelId: s.channelId || "",
    channelTitle: s.channelTitle || "",
    thumbnailUrl: thumb,
    categoryId: s.categoryId || fallbackCategory,
    durationSeconds: isoDurationSeconds(item.contentDetails?.duration),
    publishedAt: s.publishedAt ? new Date(s.publishedAt) : null,
  };
  if (p.embedWidth > 0 && p.embedHeight > 0) v.vertical = p.embedHeight > p.embedWidth;
  return v;
}

const VIDEO_PARTS = "part=snippet,contentDetails,player&maxHeight=640";

// 카테고리마다 영상 목록. 실패한 카테고리는 건너뛴다
async function fetchVideosByCategory(key) {
  const result = {};
  let units = 0;
  for (const [id, name] of Object.entries(CATEGORIES)) {
    try {
      let items = [];
      if (!SEARCH_FALLBACK[id]) {
        const body = await youtube(`videos?${VIDEO_PARTS}&chart=mostPopular&regionCode=${REGION}&maxResults=50&videoCategoryId=${id}`, key);
        units += 1;
        items = body.items || [];
      }
      if (items.length === 0) {
        const q = encodeURIComponent(SEARCH_FALLBACK[id] || name);
        const found = await youtube(`search?part=id&type=video&maxResults=30&regionCode=${REGION}&relevanceLanguage=ko&videoCategoryId=${id}&q=${q}`, key);
        units += 100;
        const ids = (found.items || []).map((x) => x.id.videoId).filter(Boolean);
        if (ids.length) {
          const body = await youtube(`videos?${VIDEO_PARTS}&id=${ids.join(",")}`, key);
          units += 1;
          items = body.items || [];
        }
      }
      const videos = items.map((it) => toVideo(it, id)).filter((v) => v.durationSeconds > 0 && v.thumbnailUrl);
      // 차트에 다른 카테고리 영상이 섞여 오면 원래 카테고리로 둔다 (앱도 영상의 categoryId를 쓴다)
      result[id] = videos;
      console.log(`  ${name}(${id}): ${videos.length}개`);
    } catch (e) {
      console.log(`  ${name}(${id}): 건너뜀 (${e.message})`);
      result[id] = [];
    }
  }
  console.log(`  YouTube 사용량 약 ${units}유닛`);
  return result;
}

// YouTube를 못 쓰면 Firestore에 이미 저장된 영상으로 채운다
async function storedVideosByCategory(db) {
  const snap = await db.collection("videos").limit(1000).get();
  const result = {};
  for (const id of Object.keys(CATEGORIES)) result[id] = [];
  snap.forEach((doc) => {
    const d = doc.data();
    if (result[d.categoryId]) result[d.categoryId].push({ videoId: doc.id, ...d, existing: true });
  });
  return result;
}

// ---------- 지우기 ----------

async function findDummyUids(db) {
  const snap = await db.collection("users")
    .where(admin.firestore.FieldPath.documentId(), ">=", DUMMY_PREFIX)
    .where(admin.firestore.FieldPath.documentId(), "<", DUMMY_PREFIX + "\uf8ff")
    .get();
  return snap.docs.map((d) => ({ uid: d.id, username: d.get("username") }));
}

async function deleteDummies(db) {
  const dummies = await findDummyUids(db);
  if (dummies.length === 0) {
    console.log("지울 더미가 없어요.");
    return new Set();
  }
  const uids = dummies.map((d) => d.uid);
  const touchedVideos = new Set();
  const touchedRatings = new Set();   // 더미가 좋아요·댓글을 남긴 남의 평가 (개수 다시 셈)

  for (const uid of uids) {
    // 더미가 쓴 평가 (하위 likes·comments까지)
    const ratings = await db.collection("ratings").where("userId", "==", uid).get();
    for (const doc of ratings.docs) {
      touchedVideos.add(doc.get("videoId"));
      await db.recursiveDelete(doc.ref);
    }
    // 더미가 남의 평가에 누른 좋아요·남긴 댓글 (이 스크립트는 더미 평가에만 남기지만, 앱으로 남겼을 수도 있어서)
    for (const group of ["likes", "comments"]) {
      try {
        const snap = await db.collectionGroup(group).where("userId", "==", uid).get();
        for (const doc of snap.docs) {
          touchedRatings.add(doc.ref.parent.parent.path);
          await doc.ref.delete();
        }
      } catch (e) {
        // 컬렉션 그룹 인덱스가 없으면 건너뛴다 (더미 평가에 달린 것은 위에서 이미 지워짐)
        console.log(`  ${group} 컬렉션 그룹 조회를 건너뜀: ${e.message.split("\n")[0]}`);
      }
    }
    // 팔로우 (더미가 하거나 받은 것)
    for (const field of ["followerId", "followingId"]) {
      const snap = await db.collection("follows").where(field, "==", uid).get();
      for (const doc of snap.docs) await doc.ref.delete();
    }
  }
  for (const d of dummies) {
    if (d.username) await db.doc(`usernames/${d.username}`).delete();
    await db.recursiveDelete(db.doc(`users/${d.uid}`));
  }
  // 남의 평가에 남은 좋아요·댓글 수를 실제 개수로 맞춘다
  for (const ratingPath of touchedRatings) {
    const ref = db.doc(ratingPath);
    const snap = await ref.get();
    if (!snap.exists) continue;
    const [likes, comments] = await Promise.all([
      ref.collection("likes").count().get(), ref.collection("comments").count().get(),
    ]);
    await ref.update({ likeCount: likes.data().count, commentCount: comments.data().count });
  }
  console.log(`더미 ${uids.length}명과 그 평가·좋아요·댓글·팔로우를 지웠어요.`);
  return touchedVideos;
}

// ---------- 예전 샘플 지우기 ----------
// 앱 개발 화면에서 만든 두 가지 샘플 (docs/FEED_PAGING_SAMPLES.md). 앱 버튼은 만든 계정으로만 지울 수 있어서 여기서 한 번에 지운다.
// - 페이징 샘플: ratings/{만든 사람}_paging-sample-v1-01~45 (가상 영상)
// - 팔로잉 샘플: users/paging-follow-v1-{만든 사람}-01~32, 그 평가(following-sample-v1-…), follows. 문서마다 sampleSet = following-feed-v1
// 가상 영상 ID나 샘플 표시가 있는 문서만 지우므로 진짜 사용자 데이터는 건드리지 않는다.

const OLD_SAMPLE_SET = "following-feed-v1";
const OLD_VIDEO_PREFIXES = ["paging-sample-v1-", "following-sample-v1-"];
const OLD_USER_PREFIX = "paging-follow-v1-";

function prefixQuery(ref, field, prefix) {
  return ref.where(field, ">=", prefix).where(field, "<", prefix + "\uf8ff");
}

async function deleteOldSamples(db) {
  const docId = admin.firestore.FieldPath.documentId();
  const ratingRefs = new Map();
  for (const prefix of OLD_VIDEO_PREFIXES) {
    (await prefixQuery(db.collection("ratings"), "videoId", prefix).get()).forEach((d) => ratingRefs.set(d.ref.path, d.ref));
  }
  (await db.collection("ratings").where("sampleSet", "==", OLD_SAMPLE_SET).get()).forEach((d) => ratingRefs.set(d.ref.path, d.ref));

  const userRefs = new Map();
  (await prefixQuery(db.collection("users"), docId, OLD_USER_PREFIX).get()).forEach((d) => userRefs.set(d.ref.path, d.ref));
  (await db.collection("users").where("sampleSet", "==", OLD_SAMPLE_SET).get()).forEach((d) => userRefs.set(d.ref.path, d.ref));

  const followRefs = new Map();
  (await db.collection("follows").where("sampleSet", "==", OLD_SAMPLE_SET).get()).forEach((d) => followRefs.set(d.ref.path, d.ref));
  (await prefixQuery(db.collection("follows"), "followingId", OLD_USER_PREFIX).get()).forEach((d) => followRefs.set(d.ref.path, d.ref));

  const videoRefs = [];
  for (const prefix of OLD_VIDEO_PREFIXES) {
    (await prefixQuery(db.collection("videos"), docId, prefix).get()).forEach((d) => videoRefs.push(d.ref));
  }

  for (const ref of ratingRefs.values()) await db.recursiveDelete(ref);   // 달린 좋아요·댓글까지
  for (const ref of followRefs.values()) await ref.delete();
  for (const ref of userRefs.values()) await db.recursiveDelete(ref);
  for (const ref of videoRefs) await ref.delete();
  console.log(`예전 샘플: 평가 ${ratingRefs.size}개, 사용자 ${userRefs.size}명, 팔로우 ${followRefs.size}개, 가상 영상 ${videoRefs.length}개를 지웠어요.`);
}

// ---------- 집계 ----------

async function recomputeVideoStats(db, videoIds) {
  const ids = [...videoIds].filter(Boolean);
  for (const videoId of ids) {
    const ref = db.doc(`videos/${videoId}`);
    const snap = await ref.get();
    if (!snap.exists) continue;
    const ratings = await db.collection("ratings")
      .where("videoId", "==", videoId).where("visibility", "==", "public").get();
    const dist = { s1: 0, s2: 0, s3: 0, s4: 0, s5: 0 };
    let sum = 0;
    ratings.forEach((r) => {
      const s = r.get("score");
      if (typeof s !== "number") return;
      sum += s;
      dist[`s${bucket(s)}`] += 1;
    });
    const count = ratings.size;
    await ref.set({
      publicRatingCount: count,
      ratingSum: count ? round1(sum) : 0,
      ratingAverage: count ? sum / count : 0,
      ratingDistribution: dist,
      statsUpdatedAt: admin.firestore.FieldValue.serverTimestamp(),
    }, { merge: true });
  }
  console.log(`영상 ${ids.length}개의 평가 집계를 다시 계산했어요.`);
}

// ---------- 만들기 ----------

async function resolveTarget(db, target) {
  if (!target) return null;
  let uid = target;
  const name = await db.doc(`usernames/${target.toLowerCase()}`).get();
  if (name.exists) uid = name.get("uid");
  const user = await db.doc(`users/${uid}`).get();
  if (!user.exists) throw new Error(`--target "${target}" 사용자를 찾지 못했어요 (아이디 또는 uid)`);
  const ratings = await db.collection("ratings")
    .where("userId", "==", uid).where("visibility", "==", "public").get();
  const list = ratings.docs.map((d) => d.data()).filter((r) => typeof r.score === "number" && r.videoId);
  console.log(`기준 사용자: ${user.get("displayName") || uid} (공개 평가 ${list.length}개)`);
  if (list.length < 2) console.log("  공개 평가가 2개보다 적어서 취향 비슷한 사람 카드에는 안 나올 수 있어요.");
  return { uid, ratings: list };
}

// 점수 하나를 c1~c3(0.5 단위)로 나누고, 최종 점수는 세 기준의 평균(0.1 단위)으로 한다 (앱과 같은 방식)
function makeScore(rand, target) {
  const criteria = {};
  for (const k of ["c1", "c2", "c3"]) {
    criteria[k] = clamp(round05(target + (rand() - 0.5) * 1.2), 0.5, 5);
  }
  const score = clamp(round1((criteria.c1 + criteria.c2 + criteria.c3) / 3), 0.5, 5);
  return { score, criteria };
}

function pick(rand, list) {
  return list[Math.floor(rand() * list.length)];
}

function shuffle(rand, list) {
  const a = [...list];
  for (let i = a.length - 1; i > 0; i--) {
    const j = Math.floor(rand() * (i + 1));
    [a[i], a[j]] = [a[j], a[i]];
  }
  return a;
}

async function seed(db, args) {
  const rand = makeRandom(args.seed);
  const target = await resolveTarget(db, args.target);

  console.log("영상 고르기:");
  const key = readApiKey();
  let byCategory = null;
  if (key) {
    byCategory = await fetchVideosByCategory(key);
    const total = Object.values(byCategory).reduce((n, v) => n + v.length, 0);
    if (total === 0) byCategory = null;
  } else {
    console.log("  YouTube API 키가 없어요 (local.properties의 YOUTUBE_API_KEY).");
  }
  if (!byCategory) {
    console.log("  Firestore에 저장된 영상으로 대신합니다.");
    byCategory = await storedVideosByCategory(db);
  }
  const allCategories = Object.keys(byCategory).filter((c) => byCategory[c].length > 0);
  if (allCategories.length === 0) throw new Error("평가할 영상이 하나도 없어요.");

  const now = Date.now();
  const DAY = 86400000;
  const usedVideos = new Map();   // videoId → 영상 정보 (새로 저장할 것)
  const ratings = [];             // { id, data }

  PERSONAS.forEach((p, idx) => {
    const uid = `${DUMMY_PREFIX}${String(idx + 1).padStart(2, "0")}`;
    p.uid = uid;
    const count = 15 + Math.floor(rand() * 16);   // 15~30개
    const chosen = new Set();

    // 1) --target과 겹치는 평가 (일치도를 노리고 별점 차이를 만든다)
    if (target && p.similarity != null) {
      const overlap = shuffle(rand, target.ratings).slice(0, Math.min(target.ratings.length, 4 + Math.floor(rand() * 5)));
      const avgDiff = (1 - p.similarity) * 4.5;   // 일치도 = 100 - 평균차이/4.5*100
      for (const r of overlap) {
        const diff = clamp(avgDiff * (0.5 + rand()), 0, 4.5) * (rand() < 0.5 ? -1 : 1);
        let wanted = clamp(r.score + diff, 0.5, 5);
        if (wanted === 0.5 || wanted === 5) wanted = clamp(r.score - diff, 0.5, 5);   // 끝에 막히면 반대로
        const score = clamp(round1(wanted), 0.5, 5);
        ratings.push(buildRating(uid, r.videoId, r.categoryId, { score, criteria: null }, "public", rand, now - rand() * 14 * DAY));
        chosen.add(r.videoId);
      }
    }

    // 2) 좋아하는 카테고리 60%, 나머지 카테고리 40% (최대한 여러 카테고리)
    const favs = p.favs.filter((c) => byCategory[c]?.length);
    const others = shuffle(rand, allCategories.filter((c) => !p.favs.includes(c)));
    let otherIdx = 0;
    let guard = 0;
    while (chosen.size < count && guard++ < 500) {
      const useFav = favs.length && rand() < 0.6;
      const cat = useFav ? pick(rand, favs) : others[otherIdx++ % Math.max(1, others.length)] || pick(rand, allCategories);
      const v = pick(rand, byCategory[cat]);
      if (!v || chosen.has(v.videoId)) continue;
      chosen.add(v.videoId);
      if (!v.existing) usedVideos.set(v.videoId, v);
      const base = 3.4 + p.mood + (useFav ? 0.6 : -0.2) + (rand() - 0.5) * 2.2;
      const visibility = rand() < 0.1 ? "private" : "public";
      ratings.push(buildRating(uid, v.videoId, v.categoryId || cat, makeScore(rand, clamp(base, 0.5, 5)), visibility, rand, now - rand() * 21 * DAY));
    }
  });

  // 3) 영상 문서 (없을 때만 만든다. 이미 있으면 그대로 두고 집계만 다시 계산)
  const videoRefs = [...usedVideos.values()];
  let created = 0;
  await inChunks(videoRefs, 300, async (chunk) => {
    const snaps = await db.getAll(...chunk.map((v) => db.doc(`videos/${v.videoId}`)));
    const batch = db.batch();
    snaps.forEach((snap, i) => {
      if (snap.exists) return;
      const v = chunk[i];
      const data = {
        title: v.title, channelId: v.channelId, channelTitle: v.channelTitle, thumbnailUrl: v.thumbnailUrl,
        categoryId: v.categoryId, durationSeconds: v.durationSeconds,
        publishedAt: v.publishedAt ? admin.firestore.Timestamp.fromDate(v.publishedAt) : null,
        fetchedAt: admin.firestore.FieldValue.serverTimestamp(),
        publicRatingCount: 0, ratingSum: 0, ratingAverage: 0,
        ratingDistribution: { s1: 0, s2: 0, s3: 0, s4: 0, s5: 0 },
      };
      if (typeof v.vertical === "boolean") data.vertical = v.vertical;
      batch.set(snap.ref, data);
      created++;
    });
    await batch.commit();
  });
  console.log(`새 영상 문서 ${created}개를 만들었어요.`);

  // 4) 좋아요·댓글 (더미 공개 평가끼리)
  const publicRatings = ratings.filter((r) => r.data.visibility === "public");
  const likes = [];
  const comments = [];
  for (const p of PERSONAS) {
    const pool = shuffle(rand, publicRatings.filter((r) => r.data.userId !== p.uid));
    pool.slice(0, 6 + Math.floor(rand() * 8)).forEach((r) => {
      likes.push({ ratingId: r.id, uid: p.uid, at: r.at + rand() * 2 * DAY });
      r.data.likeCount += 1;
    });
    pool.slice(0, 1 + Math.floor(rand() * 3)).forEach((r) => {
      comments.push({ ratingId: r.id, uid: p.uid, content: pick(rand, REPLIES), at: r.at + rand() * 3 * DAY });
      r.data.commentCount += 1;
    });
  }

  // 5) 사용자·아이디·팔로우
  const counts = {};
  for (const r of publicRatings) {
    const c = (counts[r.data.userId] ||= { total: 0, byCat: {} });
    c.total += 1;
    c.byCat[r.data.categoryId] = (c.byCat[r.data.categoryId] || 0) + 1;
  }
  const follows = [];
  PERSONAS.forEach((p, i) => {
    const others = shuffle(rand, PERSONAS.filter((o) => o !== p)).slice(0, 2 + Math.floor(rand() * 3));
    others.forEach((o) => follows.push({ from: p.uid, to: o.uid }));
  });
  const ts = (ms) => admin.firestore.Timestamp.fromMillis(Math.min(ms, now));

  const writer = db.bulkWriter();
  PERSONAS.forEach((p, i) => {
    const c = counts[p.uid] || { total: 0, byCat: {} };
    const joined = now - (25 + i) * DAY;
    writer.set(db.doc(`users/${p.uid}`), {
      username: p.username, displayName: p.name, photoUrl: "", introduction: p.intro, bannerVideoId: null,
      categoryIds: p.favs, publicRatingCount: c.total, publicRatingCountsByCategory: c.byCat,
      followerCount: follows.filter((f) => f.to === p.uid).length,
      followingCount: follows.filter((f) => f.from === p.uid).length,
      createdAt: ts(joined), updatedAt: ts(joined),
    });
    writer.set(db.doc(`usernames/${p.username}`), { uid: p.uid, createdAt: ts(joined) });
  });
  for (const f of follows) {
    writer.set(db.doc(`follows/${f.from}_${f.to}`), {
      followerId: f.from, followingId: f.to, createdAt: ts(now - rand() * 20 * DAY),
    });
  }
  for (const r of ratings) {
    writer.set(db.doc(`ratings/${r.id}`), { ...r.data, createdAt: ts(r.at), updatedAt: ts(r.at) });
  }
  for (const l of likes) {
    writer.set(db.doc(`ratings/${l.ratingId}/likes/${l.uid}`), { userId: l.uid, createdAt: ts(l.at) });
  }
  for (const c of comments) {
    writer.set(db.collection(`ratings/${c.ratingId}/comments`).doc(), {
      userId: c.uid, content: c.content, createdAt: ts(c.at), updatedAt: ts(c.at),
    });
  }
  await writer.close();

  const catCount = new Set(ratings.map((r) => r.data.categoryId)).size;
  console.log(`더미 ${PERSONAS.length}명, 평가 ${ratings.length}개 (카테고리 ${catCount}개), 팔로우 ${follows.length}개, 좋아요 ${likes.length}개, 댓글 ${comments.length}개를 만들었어요.`);
  return new Set(ratings.map((r) => r.data.videoId));
}

function buildRating(uid, videoId, categoryId, { score, criteria }, visibility, rand, at) {
  const band = score >= 4 ? "high" : score >= 2.5 ? "mid" : "low";
  const data = {
    userId: uid, videoId, categoryId: categoryId || "", score,
    comment: rand() < 0.8 ? pick(rand, COMMENTS[band]) : "",
    visibility, likeCount: 0, commentCount: 0,
  };
  if (criteria) data.criteria = criteria;
  return { id: `${uid}_${videoId}`, data, at };
}

// ---------- 실행 ----------

async function main() {
  const args = parseArgs(process.argv);
  const emulator = process.env.FIRESTORE_EMULATOR_HOST;
  if (!emulator && !process.env.GOOGLE_APPLICATION_CREDENTIALS) {
    throw new Error("GOOGLE_APPLICATION_CREDENTIALS에 서비스 계정 키 경로를 넣어 주세요 (README.md 참고).");
  }
  admin.initializeApp({ projectId: args.project });
  const db = admin.firestore();
  console.log(`대상: ${emulator ? `에뮬레이터 ${emulator}` : `프로젝트 ${args.project}`}`);

  if (args.deleteOldSamples) {
    await deleteOldSamples(db);
    console.log("끝.");
    return;
  }
  const removedVideos = await deleteDummies(db);
  let seededVideos = new Set();
  if (!args.delete) seededVideos = await seed(db, args);
  await recomputeVideoStats(db, new Set([...removedVideos, ...seededVideos]));
  console.log("끝.");
}

main().catch((e) => {
  console.error(`실패: ${e.message}`);
  process.exit(1);
});
