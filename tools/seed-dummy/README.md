# 시연용 더미 데이터 (seed-dummy)

앱에서는 남의 문서를 쓸 수 없어서(보안 규칙) **관리자 권한 스크립트**로 더미 사용자와 평가를 만든다. 앱 코드에는 들어가지 않는다.

## 만드는 것

- 사용자 12명: uid `dummy-01` ~ `dummy-12`, 아이디 `dummy_minji` 같은 이름. 프로필 사진은 없음(기본 사진)
- 평가 약 270개: 앱의 관심 주제 **14개 카테고리 전부**에서 고른 YouTube 영상에 사람마다 15~30개
  - 사람마다 좋아하는 카테고리 3개(60%) + 나머지 카테고리(40%)
  - 공개 90%, 나만 보기 10%. 세부 기준 c1~c3와 한줄평(80%)
  - 작성 시각은 최근 3주 사이로 흩어 둠
- `--target`을 주면 그 사람이 공개로 평가한 영상을 더미 9명이 **일치도 95%~40%**로 같이 평가 → 피드의 "나와 취향이 비슷한 사람" 카드에 나옴
- 더미끼리 팔로우(34개 안팎), 좋아요(110개 안팎), 댓글(30개 안팎)
- 영상 문서가 없으면 만들고, 건드린 영상의 공개 평가 집계를 다시 계산

진짜 사용자의 평가·팔로우·좋아요에는 아무것도 쓰지 않는다. `--target` 사람의 평가는 읽기만 한다.

## 준비 (한 번만)

1. **서비스 계정 키 받기**: Firebase 콘솔 → 프로젝트 설정 → 서비스 계정 → "새 비공개 키 생성".
   받은 JSON은 **저장소 밖**(예: `C:\keys\viewit-admin.json`)에 둔다. 절대 커밋하지 않는다.
   (콘솔 권한이 없으면 프로젝트 관리자에게 받는다)
2. 패키지 설치
   ```powershell
   cd tools/seed-dummy
   npm install
   ```
3. YouTube API 키는 `local.properties`의 `YOUTUBE_API_KEY`를 그대로 읽는다(화면에 찍지 않음).
   키가 없거나 YouTube가 실패하면 Firestore에 이미 저장된 영상으로 대신한다.

## 실행

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\keys\viewit-admin.json"
node seed.js --target 내아이디
```

- 다시 실행하면 기존 더미를 지우고 새로 만든다(중복 없음).
- `--target` 없이 실행하면 취향 비슷한 사람 카드용 겹치는 평가만 빠진다.
- YouTube 사용량: 한 번에 약 214유닛 (인기 차트 12번 + 여행·교육은 인기 차트가 없어 검색 2번 × 100유닛). 하루 한도 10,000유닛.

## 지우기

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\keys\viewit-admin.json"
node seed.js --delete
```

더미가 쓴 평가(좋아요·댓글 포함), 더미의 팔로우, 아이디, 사용자 문서를 지우고 영상 집계를 다시 계산한다.
더미 때문에 새로 생긴 영상 문서는 남는다(평가 집계는 0으로 돌아감). 진짜 사용자가 앱에서 영상을 볼 때 쓰는 것과 같은 문서라 남아도 문제없다.

## 예전 샘플 지우기

예전에 앱 개발 화면(Cloud Firestore 화면)에서 만든 샘플 두 가지를 지운다 (`docs/FEED_PAGING_SAMPLES.md`).
앱의 삭제 버튼은 샘플을 만든 계정으로만 쓸 수 있어서, 누가 만들었는지 몰라도 여기서 한 번에 지운다.

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS = "C:\keys\viewit-admin.json"
node seed.js --delete-old-samples
```

| 지우는 것 | 찾는 방법 |
|---|---|
| 페이징 샘플 평가 45개 (만든 계정마다) | 영상 ID가 `paging-sample-v1-`로 시작 |
| 팔로잉 샘플 작성자 32명 · 평가 64개 · 팔로우 31개 | `sampleSet = following-feed-v1` 표시, 사용자 ID `paging-follow-v1-`, 영상 ID `following-sample-v1-` |

샘플 평가에 달린 좋아요·댓글도 같이 지운다. 진짜 사용자의 평가·팔로우는 건드리지 않는다 (에뮬레이터에서 확인).
이 옵션은 예전 샘플만 지우고 더미는 그대로 둔다.

## 에뮬레이터에서 먼저 확인하기

```powershell
cd firestore-tests
npx firebase-tools emulators:start --only firestore --project demo-viewit
# 다른 창에서
$env:FIRESTORE_EMULATOR_HOST = "127.0.0.1:8080"
node ../tools/seed-dummy/seed.js --project demo-viewit
```

## 옵션

| 옵션 | 뜻 |
|---|---|
| `--target <아이디 또는 uid>` | 이 사람과 취향이 비슷한 더미를 만든다 |
| `--delete` | 더미를 지우기만 한다 |
| `--delete-old-samples` | 예전 앱 개발 화면 샘플(페이징·팔로잉)만 지운다 |
| `--project <id>` | 기본 `viewit-ff617` |
| `--seed <숫자>` | 난수 시드. 같으면 같은 사람·별점 조합 (영상 목록은 YouTube 인기 차트에 따라 바뀜) |
