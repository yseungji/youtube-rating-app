# Firestore 데이터 구조

이 문서는 Viewit의 1.3 데이터 구조 설계입니다. 문서에 정의한 컬렉션, 보안 규칙, 집계 로직이 모두 구현되었다는 의미는 아닙니다.

기준: 2026-11-03 팀 요구사항 정리와 [Figma Page 4 · 5탭 UI](https://www.figma.com/design/wEfyU89iY8HaVx42LV1ENB/?node-id=63-556).

## 확정한 기준

- 카테고리는 `categories`, 평가는 `ratings`, 자기소개는 `introduction`으로 명명합니다.
- 카테고리 ID는 YouTube 카테고리 ID 문자열로 통일합니다.
- 사용자 한 명이 영상 하나에 평가 하나를 작성하고, 이후 같은 평가를 수정합니다.
- 별점은 1~5점 정수이며 한줄평은 선택 입력입니다.
- 공개 범위는 `public` / `private`입니다. 평가 작성·수정 시 각 평가의 공개 범위를 선택합니다.
- 비공개 평가는 작성자만 읽으며 공개 피드, 다른 사용자의 평가 목록, 공개 집계에서 제외합니다.
- 리스트는 나중에 보기 하나만 제공합니다. 나중에 보기는 평가가 아닌 영상에 연결합니다.
- 앱 시청 기록은 재생 시작 시 기록하고, 같은 영상을 다시 재생하면 마지막 시각을 갱신합니다.
- 카테고리의 인기 평가는 공개 평가의 좋아요 많은 순입니다.
- 사용자 차단을 포함합니다. 개인 콘텐츠 숨김과 공유받은 영상 기능은 제외합니다.
- 새 평가는 해당 작성자의 평가를 마지막으로 확인한 이후 작성된 공개 평가입니다.
- 프로필 사진은 사용자가 앨범에서 고른 사진을 Firebase Storage에 올려 사용합니다. Google 계정 사진은 쓰지 않습니다. (2026-11-12 팀 합의로 "Storage 사용 안 함" 결정을 변경)

## 1. 전체 컬렉션·문서 구조

`{…}`는 문서 ID입니다. 하위 컬렉션은 위 사용자 또는 평가 문서에 속합니다.

```text
Firestore
|
|-- users [사용자 프로필]
|   `-- {uid} [Firebase Authentication UID]
|       |-- username: String                         사용자 아이디
|       |-- displayName: String                      표시 이름
|       |-- photoUrl: String                         프로필 사진 URL(Storage), 없으면 빈 문자열
|       |-- introduction: String                     자기소개, 선택·최대 40자
|       |-- bannerVideoId: String | null             프로필 배너로 고른 영상 ID, 안 골랐으면 null
|       |-- categoryIds: Array<String>               관심 카테고리, 최소 3개
|       |-- publicRatingCount: Integer               공개 평가 수
|       |-- publicRatingCountsByCategory: Map<String, Integer>
|       |                                             카테고리별 공개 평가 수
|       |-- followerCount: Integer                   팔로워 수
|       |-- followingCount: Integer                  팔로잉 수
|       |-- createdAt: Timestamp                     가입 시각
|       |-- updatedAt: Timestamp                     프로필 수정 시각
|       |
|       |-- settings [본인 설정]
|       |   `-- privacy [고정 문서]
|       |       |-- watchHistoryVisibility: String   (2026-11-29부터 안 씀: 시청 기록은 본인만)
|       |       |-- watchLaterVisibility: String     (2026-11-29부터 안 씀: 나중에 보기는 본인만)
|       |       |-- subscriptionVisibility: String   구독 채널 공개 범위 (없으면 나만 보기, 2026-12-07)
|       |       `-- updatedAt: Timestamp
|       |
|       |-- integrations [본인 연동 정보]
|       |   `-- youtube [고정 문서]
|       |       |-- connected: Boolean               YouTube 연동 여부
|       |       |-- connectedAt: Timestamp           연동 시각, 연결 시 저장
|       |       `-- updatedAt: Timestamp
|       |
|       |-- fcmTokens [푸시 알림 토큰, 본인 전용]
|       |   `-- {FCM 토큰} [문서 ID = 기기 토큰]
|       |       |-- platform: String                 "android"
|       |       `-- updatedAt: Timestamp             앱을 켤 때·토큰이 바뀔 때 저장
|       |
|       |-- hiddenVideos [관심 없음: 동영상, 본인 전용]
|       |   `-- {videoId}  title: String, createdAt: Timestamp
|       |-- hiddenChannels [관심 없음: 채널, 본인 전용]
|       |   `-- {channelId}  title: String, createdAt: Timestamp
|       |-- hiddenRatings [숨긴 리뷰, 본인 전용, 5.5]
|       |   `-- {ratingId}  ratingId: String, videoId: String, authorId: String, createdAt: Timestamp
|       |-- hiddenComments [숨긴 댓글, 본인 전용, 5.5]
|       |   `-- {ratingId}_{commentId}  ratingId: String, commentId: String, authorId: String, createdAt: Timestamp
|       |
|       |-- subscriptions [구독 채널, 8.2]
|       |   `-- {channelId} [문서 ID = YouTube 채널 ID]
|       |       |-- title: String                    채널 이름
|       |       |-- thumbnailUrl: String             채널 사진
|       |       |-- order: Number                    YouTube가 준 순서 (관련성 순)
|       |       `-- updatedAt: Timestamp             주인 앱이 연동할 때·하루 한 번 통째로 다시 올림
|       |
|       |-- watchHistory [앱에서 본 영상]
|       |   `-- {videoId}
|       |       `-- lastWatchedAt: Timestamp         마지막 재생 시작 시각
|       |
|       |-- watchLater [나중에 볼 영상]
|       |   `-- {videoId}
|       |       `-- createdAt: Timestamp             보관 시각
|       |
|       |-- blockedUsers [본인이 차단한 사용자]
|       |   `-- {차단한 사용자 UID}
|       |       `-- createdAt: Timestamp             차단 시각
|       |
|       `-- ratingReadStates [본인의 평가 확인 상태]
|           `-- {평가 작성자 UID}
|               `-- lastCheckedAt: Timestamp         해당 작성자 평가의 마지막 확인 시각
|
|-- usernames [아이디 중복 방지]
|   `-- {username} [정규화한 사용자 아이디]
|       |-- uid: String                              아이디 소유자 UID
|       `-- createdAt: Timestamp
|
|-- categories [카테고리 목록]
|   `-- {categoryId} [YouTube 카테고리 ID]
|       |-- name: String                             카테고리 이름
|       |-- sortOrder: Integer                       표시 순서
|       `-- isActive: Boolean                        앱에서 사용하는지
|
|-- videos [영상 정보와 평가 집계]
|   `-- {videoId} [YouTube 영상 ID]
|       |-- title: String                            영상 제목
|       |-- channelId: String                        YouTube 채널 ID
|       |-- channelTitle: String                     채널 이름
|       |-- thumbnailUrl: String                     썸네일 URL
|       |-- categoryId: String                       카테고리 ID
|       |-- durationSeconds: Integer                 재생 시간, 초
|       |-- vertical: Boolean                        세로 영상(쇼츠)인지. YouTube player.embedWidth/Height로 판단 (2026-12-01, 따로 저장해 규칙 반영 전에도 다른 필드 저장은 그대로)
|       |-- publishedAt: Timestamp                   영상 게시 시각
|       |-- fetchedAt: Timestamp                     영상 정보 수집 시각
|       |-- publicRatingCount: Integer               공개 평가 수
|       |-- ratingSum: Double                        공개 별점 합계 (0.1 단위 소수 포함)
|       |-- ratingAverage: Double                    공개 별점 평균
|       |-- ratingDistribution: Map<String, Integer>
|       |   |-- s1: Integer                          0.5~1.9점 평가 수
|       |   |-- s2: Integer                          2.0~2.9점 평가 수
|       |   |-- s3: Integer                          3.0~3.9점 평가 수
|       |   |-- s4: Integer                          4.0~4.9점 평가 수
|       |   `-- s5: Integer                          5.0점 평가 수
|       `-- statsUpdatedAt: Timestamp                집계 갱신 시각
|
|-- ratings [평가 원본]
|   `-- {uid}_{videoId} [사용자당 영상별 평가 하나]
|       |-- userId: String                           작성자 UID
|       |-- videoId: String                          영상 ID
|       |-- categoryId: String                       연결된 영상의 카테고리 ID
|       |-- score: Double                            0.5~5.0 (0.1 단위, 세부 기준 3개 평균)
|       |-- criteria: Map<String, Double>            선택. c1~c3 각 0.5~5.0 (0.5 단위)
|       |-- comment: String                          선택 한줄평, 미입력 시 빈 문자열
|       |-- visibility: String                       public 또는 private
|       |-- likeCount: Integer                       평가 좋아요 수
|       |-- commentCount: Integer                    댓글 수
|       |-- createdAt: Timestamp                     최초 작성 시각
|       |-- updatedAt: Timestamp                     마지막 수정 시각
|       |
|       |-- likes [평가 좋아요]
|       |   `-- {uid} [좋아요를 누른 사용자 UID]
|       |       |-- createdAt: Timestamp
|       |       `-- userId: String               누른 사람 (2026-11-28부터, 내 활동 조회용)
|       |       `-- createdAt: Timestamp
|       |
|       `-- comments [평가에 달린 댓글]
|           `-- {자동ID}
|               |-- userId: String                   댓글 작성자 UID
|               |-- content: String                  댓글 내용
|               |-- createdAt: Timestamp
|               `-- updatedAt: Timestamp
|
|-- follows [팔로우 관계]
|   `-- {followerId}_{followingId}
|       |-- followerId: String                       팔로우하는 사용자 UID
|       |-- followingId: String                      팔로우받는 사용자 UID
|       `-- createdAt: Timestamp                     팔로우 시각
|
`-- reports [리뷰·댓글 신고, 5.5]
    `-- {reporterUid}_{targetType}_{targetKey}
        |-- reporterId: String                       신고자 UID
        |-- targetType: String                       rating 또는 comment
        |-- targetId: String                         리뷰 ID 또는 댓글 ID
        |-- ratingId: String                         대상 리뷰 ID (댓글은 부모 리뷰 ID)
        |-- videoId: String                          영상 ID (선택)
        |-- targetAuthorId: String                   신고 대상 작성자 UID
        |-- reason: String                           spam | abusive | spoiler | inappropriate | other
        |-- detail: String                           선택 상세 사유 (최대 300자)
        `-- createdAt: Timestamp                     신고 시각
```

### Firebase Storage

```text
Storage
|
`-- profileImages [프로필 사진]
    `-- {uid}.jpg                                    512×512 JPEG, 사용자당 파일 하나
```

- 프로필 만들기(3.2)에서 고른 사진을 512×512 JPEG로 줄여 올리고, 받은 다운로드 URL을 `users/{uid}.photoUrl`에 저장합니다.
- 프로필 편집(6.3)에서 사진을 바꾸면 같은 파일(`profileImages/{uid}.jpg`)에 덮어쓰고 새 다운로드 URL로 `photoUrl`을 고칩니다. 아이디를 바꾸면 한 트랜잭션에서 `usernames/{새 아이디}`를 예약하고(다른 사람 것이면 거절) `usernames/{옛 아이디}`를 지운 뒤 `users/{uid}`를 고칩니다.
- 파일 이름을 `{uid}.jpg` 하나로 고정해, 다시 올리거나 사진을 바꾸면 같은 파일을 덮어씁니다.
- 사진을 고르지 않으면 파일을 만들지 않고 `photoUrl`은 빈 문자열입니다. 화면에서는 기본 프로필 그림(`avatar_default`)을 보여 줍니다.

### 자료형과 공통 저장 규칙

| 표기 | Java에서 사용하는 형태 | 규칙 |
|---|---|---|
| String | `String` | 연결 ID는 Firestore Reference 대신 문자열로 통일 |
| Integer | `long` / `Long` | 별점·개수·초 단위 시간 |
| Double | `double` / `Double` | 평균 별점 |
| Boolean | `boolean` / `Boolean` | 참·거짓 |
| Timestamp | Firebase `Timestamp` | 앱에서 기록하는 작성·수정 시각은 서버 시각 사용 |
| Array<String> | `List<String>` | 관심 카테고리 ID |
| Map<String, Integer> | `Map<String, Long>` | 카테고리별 개수·별점 분포 |

- 문서 ID에 이미 포함된 ID는 별도 필드로 반복하지 않습니다. 다만 다른 컬렉션에서 작성자·영상별로 조회하는 `ratings`, `follows`에는 조회용 ID 필드를 둡니다.
- `ratings.categoryId`는 카테고리별 인기 평가 조회용이며 `videos.categoryId`와 동일하게 유지합니다.
- 합성 문서 ID 생성 방식은 저장·조회·보안 규칙에서 공통으로 사용하고, 입력 ID가 달라도 같은 문서 ID가 생성되지 않도록 규칙을 정합니다.
- 영상 제목·썸네일은 우선 `videos`에서 읽습니다. 시청 기록과 나중에 보기에는 중복 저장하지 않습니다.
- 사용자 아이디는 영문·숫자·밑줄 3~20자로 검증하고 소문자로 정규화합니다. 아이디 예약과 프로필 저장은 트랜잭션으로 처리합니다.
- 평가하지 않은 영상에는 평가 문서를 만들지 않습니다. 0점을 미평가 표시로 저장하지 않습니다.

## 2. 저장·갱신·공개 기준

### 평가와 공개 집계

- 각 평가의 `visibility`가 공개 범위의 기준입니다. 사용자 설정에 평가의 기본 공개 범위 필드는 두지 않습니다.
- 공개 평가만 피드, 다른 사용자 프로필, 영상 평균·분포, 평가자 추천용 개수에 포함합니다.
- 본인의 평가 목록에는 본인의 공개·비공개 평가를 모두 표시합니다.
- 본인 전체 평가 수는 본인 평가 조회로 계산하고, 다른 사용자에게는 공개 평가 수를 표시합니다.
- 새 평가의 좋아요 수와 댓글 수는 0으로 시작합니다.
- `ratings`가 원본이고 영상·사용자의 개수와 평균·분포는 집계값입니다.
- 2026-11-11 결정: 영상 상세 통계는 별도 서버 함수 없이 Firestore 집계 쿼리로 조회합니다. 팔로우 여부와 관계없이 해당 영상의 유효한 공개 평가 전체(본인 공개 평가 포함)가 대상입니다.
- 화면 진입·새로고침·평가 저장/수정/삭제 성공 시 통계와 공개 목록을 다시 조회합니다. 실시간 구독은 하지 않는다.
- 평균·개수·합계와 1~5점별 개수를 조회하며, 현재 페이지의 항목 개수로 전체 통계를 계산하지 않습니다. 공개↔비공개 변경도 재조회 결과에 반영됩니다.
- 2026-11-21 결정: 카테고리 평점순 정렬(`videos.categoryId`, `ratingAverage` 내림차순)을 지원하기 위해 평가 저장·수정·삭제(`RatingRepository.saveRating`/`deleteRating`) 시 `videos/{videoId}`의 `publicRatingCount`·`ratingSum`·`ratingAverage`·`ratingDistribution`·`statsUpdatedAt`을 트랜잭션으로 함께 갱신합니다(`SetOptions.merge()`로 영상 기본 정보 필드는 유지). `statsUpdatedAt`이 아직 없거나 기존 분포가 어긋난 문서는 서버 집계 쿼리로 보정합니다. 사용자·카테고리 집계는 아직 별도 구현 범위로 남습니다.
- 요약 쿼리와 점수별 개수 쿼리는 동일 시점의 원자적 조회가 아닙니다. 개수·합계가 불일치하면 성공으로 표시하지 않고 재조회할 수 있도록 오류를 전달합니다.
- 집계 오류를 '평가 없음'으로 처리하지 않습니다. 집계용 복합 인덱스 정의는 `firestore.indexes.json`에 있으며 실제 프로젝트 반영과 조회 검증은 별도입니다.
- 공개 평가가 없으면 개수·합계·평균·분포를 0으로 두고 화면에는 평균을 `—`로 표시합니다.

### 기록·관계

| 동작 | 저장 기준 |
|---|---|
| 영상 재생 시작 | `watchHistory/{videoId}.lastWatchedAt` 생성 또는 갱신 |
| 나중에 보기 추가 | `watchLater/{videoId}` 생성 |
| 나중에 보기 취소 | 해당 문서 삭제 |
| 평가 좋아요 | `ratings/{ratingId}/likes/{uid}` 생성 |
| 좋아요 취소 | 해당 좋아요 문서 삭제 |
| 팔로우 | `follows/{내 UID}_{상대 UID}` 생성 + `users/{내 UID}/ratingReadStates/{상대 UID}.lastCheckedAt` 초기화(한 batch). 자기 자신 팔로우 금지 |
| 언팔로우 | 위 두 문서 삭제 |
| 차단 | `blockedUsers/{상대 UID}` 생성 |
| 차단 해제 | 해당 차단 문서 삭제 |

차단 처리 기준 (2026-11-26, `BlockRepository`):

- 차단하면 `blockedUsers/{상대 UID}` 생성과 함께 서로의 팔로우 문서(내 팔로우와 내 `ratingReadStates/{상대 UID}`, 상대가 나를 팔로우한 문서)를 한 batch로 지웁니다. 차단을 해제해도 끊긴 팔로우는 되살리지 않습니다.
- 차단당한 사람은 나를 다시 팔로우할 수 없습니다 (Security Rules `follows` create).
- 내 화면에서 차단한 사람을 숨깁니다: 상대 프로필은 차단 안내만, 팔로워·팔로잉 목록과 온보딩 추천에서 제외.
- 피드·영상 상세·댓글에서는 `BlockRepository.loadBlockedIds(myUid, …)`로 받은 UID의 평가·댓글을 화면에서 거릅니다 (해당 화면 담당자 연계).
- 한계: 차단 목록은 본인만 읽으므로, 차단당한 사람이 내 공개 평가·공개 프로필을 읽는 것은 규칙으로 막지 않습니다. 기존 댓글도 지우지 않습니다.

### 새 평가 개수

1. 처음 팔로우할 때 `ratingReadStates/{작성자 UID}.lastCheckedAt`을 현재 시각으로 초기화합니다.
2. 해당 작성자의 공개 평가 중 `createdAt > lastCheckedAt`인 평가를 새 평가로 셉니다.
3. 해당 작성자의 평가 목록을 열어 정상적으로 불러오면 확인 시각을 갱신하고 표시를 해제합니다.
4. 팔로잉 목록만 보거나 평가 목록 조회에 실패했을 때는 확인 시각을 갱신하지 않습니다.
5. 기존 평가 수정은 새 평가에 포함하지 않습니다. `updatedAt`이 아닌 `createdAt`을 사용합니다.
6. 새 평가 개수 자체는 별도 필드에 저장하지 않습니다. 사용자별 확인 시각으로 계산합니다.

현재 기준은 작성자별 목록 확인이며, 평가 한 개마다 읽음 문서를 만들지는 않습니다. 구현 시 조회 중 추가된 평가까지 확인 처리되지 않도록 조회 기준 시각을 일관되게 사용합니다.

### 접근 범위

- `integrations`, `blockedUsers`, `ratingReadStates`, `fcmTokens`와 `settings`의 다른 문서는 본인 전용입니다.
- 푸시 알림 (2026-11-29): 서버 함수(`functions/index.js`)가 `ratings/{id}/likes/{uid}`·`ratings/{id}/comments/{id}` 생성을 보고, 평가 주인의 `fcmTokens` 전부로 data 메시지를 보냅니다. 자기 평가에 자기가 누른 것과 평가 주인이 차단한 사람의 반응은 보내지 않고, 폐기된 토큰은 함수가 지웁니다. 로그아웃하면 앱이 이 기기 토큰 문서를 지우고 토큰을 폐기합니다.
- `settings/privacy`는 로그인한 사람이 읽을 수 있습니다 (다른 사람 프로필에 어떤 탭을 보여 줄지 정함). 쓰기는 본인만, 값은 `public` / `followers` / `private`.
- 시청 기록(`watchHistory`)·나중에 보기(`watchLater`)는 **본인만** 읽습니다 (2026-11-29 결정, 다른 사람 프로필에서 뺌).
- 구독 채널(`subscriptions`)은 `subscriptionVisibility`를 따릅니다. **값이 없으면 전체 공개**, `followers`는 `follows/{읽는 사람}_{주인}`이 있을 때, 주인이 읽는 사람을 차단했으면 못 읽습니다. 주인 앱이 YouTube(subscriptions.list, 50개당 1유닛, 최대 200개)에서 받아 올리고, YouTube 연동을 해제하면 지웁니다.
- 관심 없음(2026-11-30): 카테고리 영상 줄 ⋮ → 이 동영상/이 채널 관심 없음. `hiddenVideos`·`hiddenChannels`에 저장하고 카테고리의 모든 목록(추천·인기순·평점순·구독 채널)에서 거릅니다. 설정 → 관심 없음 목록에서 되돌립니다. 탈퇴 때 함께 지웁니다.
- 카테고리 "추천"(2026-11-30)은 저장하지 않고 앱에서 계산합니다: 인기 차트(전체 + 자주 평가하는 카테고리 2개)를 내 선호 태그·카테고리 비중으로 다시 줄 세우고, 이미 평가한 영상과 숨긴 것은 뺍니다.
- 프로필 "성향" 탭은 따로 저장하지 않고 공개 평가(`ratings`)와 저장된 영상(`videos`의 채널 이름)으로 앱에서 계산합니다.
- 비공개 평가와 그 하위 좋아요·댓글은 평가 작성자에게만 읽기를 허용합니다.
- 프로필의 공개 문서에는 이메일·비밀번호·OAuth 토큰을 넣지 않습니다.
- 실제 접근 제어는 Security Rules와 필요한 서버 처리로 구현합니다. 문서 경로만으로 보호되지는 않습니다.

### 보안 규칙 (6.4)

규칙 파일은 저장소 루트의 `firestore.rules`, `storage.rules`이고 `firebase.json`이 위치를 가리킵니다.

| 경로 | 읽기 | 쓰기 |
|---|---|---|
| `users/{uid}` | 로그인한 사람 | 본인만 |
| `users/{uid}/…` (integrations, blockedUsers, ratingReadStates 등) | 본인만 | 본인만 |
| `users/{uid}/settings/privacy` | 로그인한 사람 | 본인만, 공개 범위 값 3가지만 |
| `users/{uid}/watchLater`, `watchHistory` | 본인만 | 본인만 |
| `users/{uid}/subscriptions` | 본인, 또는 구독 채널 공개 범위가 허용하고 차단당하지 않은 사람 | 본인만 |
| `usernames/{username}` | 로그인한 사람 | 본인 uid로만 만들기·지우기, 아이디 형식 검사 |
| `follows/{followerId}_{followingId}` | 로그인한 사람 | 팔로우한 본인만 만들기, 자기 자신 금지, 상대가 나를 차단했으면 금지. 지우기는 팔로우한 사람·팔로우당한 사람 |
| `ratings/{uid}_{videoId}` | 공개이거나 내 평가 (없는 문서는 "없음"으로 읽힘) | 작성자만. 별점 1~5 정수, 공개 범위 public·private. **누구나 공개 평가의 `likeCount`·`commentCount`만 ±1** |
| `ratings/…/likes/{uid}`, `…/comments/…/likes/{uid}` | 로그인한 사람 | 본인 uid 문서만 |
| 컬렉션 그룹 `comments`, `likes` (내 활동) | `userId`가 나인 문서만 | (위 규칙 그대로) |
| `ratings/…/comments/{id}` | 평가가 공개이거나 내 평가 | 본인 이름으로만 쓰기(1~1000자), 삭제는 작성자. **누구나 `likeCount`만 ±1** |
| `videos/{videoId}` | 로그인한 사람 | 로그인한 사람, 영상 정보 8개 + 집계 5개 필드만. 삭제 금지 |
| `categories` | 로그인한 사람 | 막음 |
| `reports/{reportId}` | 신고자 본인(중복 확인 포함) | 로그인한 사람 본인 이름으로만 생성(사유·대상 검증, 자기 글 신고 금지), 수정·삭제 막음 |
| Storage `profileImages/{uid}.jpg` | 로그인한 사람 | 본인만, 이미지, 2MB 미만 |

- **다른 사람 평가를 조회할 때는 반드시 `visibility == public` 조건을 넣어야** 합니다. 조건이 없으면 비공개 평가가 섞일 수 있어서 조회 전체가 거절됩니다.
- 디버그용 샘플 생성기(`FollowingFeedSamples`)는 다른 uid의 문서를 쓰므로 규칙 적용 후에는 막힙니다.

**테스트 (에뮬레이터, 실제 프로젝트에는 접속하지 않음)**: `firestore-tests` 폴더에서 `npm install` 한 번, 이후 `npm test`. Java 11 이상이 필요합니다.

**콘솔 적용 순서 (팀이 정한 날)**
1. 콘솔 → Firestore Database → 규칙, Storage → 규칙에서 지금 규칙을 복사해 백업
2. `firestore.rules`, `storage.rules` 내용을 붙여 넣고 게시 (또는 `firebase deploy --only firestore:rules,storage`)
3. 각자 자기 기능(평가 저장·수정·삭제, 좋아요, 댓글, 나중에 보기, 팔로우, 프로필 만들기·편집, 탈퇴) 확인
4. 막히는 기능이 있으면 Logcat의 `PERMISSION_DENIED`를 공유하고, 급하면 1번의 백업으로 되돌리기
- 탈퇴·평가 삭제 시 하위 컬렉션과 연결 데이터도 정리해야 합니다. 부모 문서 삭제만으로 하위 문서가 자동 삭제되지는 않습니다.
- 탈퇴 정리 순서 (2026-11-27, 앱 `AccountRepository`): ① `ratings`에서 내 평가를 `RatingRepository.deleteRating`으로 하나씩 삭제(영상 집계 함께 갱신) ② `follows` 양방향, `users/{uid}`의 `watchLater`·`watchHistory`·`blockedUsers`·`ratingReadStates`·`settings`·`integrations`·`fcmTokens`, Storage `profileImages/{uid}.jpg` ③ `users/{uid}`·`usernames/{username}` ④ Firebase 계정. 실패하면 멈추고, 다시 탈퇴하면 남은 것부터 지웁니다.
- 탈퇴해도 남는 것: 내가 다른 사람 평가에 남긴 좋아요·댓글(좋아요 문서에 작성자 필드가 없고, 댓글을 사람별로 찾으려면 컬렉션 그룹 색인이 필요), 다른 사람이 내 평가에 단 좋아요·댓글(평가가 없어져 규칙상 읽을 수 없음).
- 내 활동(내가 좋아요한 리뷰·내가 쓴 댓글 목록)은 본인 전용입니다. 2026-11-28: 컬렉션 그룹 `comments`·`likes`를 `userId == 나`, `createdAt` 최신순으로 조회합니다(색인 `firestore.indexes.json`, 규칙 `{path=**}/comments`·`{path=**}/likes`는 본인 것만 읽기). 평가 좋아요는 이날부터 `userId`를 함께 저장해서, 그 전에 누른 좋아요는 목록에 나오지 않습니다.
- Storage `profileImages/{uid}.jpg`는 로그인한 사용자만 읽고, 본인만 올리거나 바꿉니다. 이미지 형식과 크기(2MB 미만)도 Storage 규칙으로 제한합니다.
- 탈퇴 시 Storage의 프로필 사진도 지워야 합니다. Firestore 문서를 지워도 Storage 파일은 자동으로 삭제되지 않습니다.
- 부적절한 프로필 사진의 차단·검수는 과제 범위에서 제외하고 배포 전에 결정합니다.
- `users/{uid}.bannerVideoId`는 본인만 바꿀 수 있습니다. 실제 규칙은 6.4 보안 규칙 작업에서 콘솔에 반영합니다.

### 프로필 배너

프로필 상단 배너(6.1)는 아래 순서로 정합니다. 배너용 사진은 올리지 않고, Storage도 쓰지 않습니다.

1. `bannerVideoId`가 있고, 그 영상의 내 평가 `ratings/{uid}_{bannerVideoId}`가 남아 있으며 `visibility == public`이면 그 영상의 썸네일 `https://i.ytimg.com/vi/{videoId}/hqdefault.jpg`를 씁니다.
2. 1단계에 해당하지 않으면 그 사용자의 공개 평가 중 `score`가 가장 높은 영상의 썸네일을 씁니다. 점수가 같으면 `createdAt`이 최근인 평가를 고릅니다.
3. 공개 평가가 하나도 없으면 기본 그라데이션 배너(`bg_profile_banner_default`)를 보여 줍니다.

- 비공개 평가 영상은 배너에 쓰지 않습니다. 2단계 조회에는 `visibility == public` 조건을 반드시 넣습니다.
- `bannerVideoId`로 고른 평가를 나중에 비공개로 바꾸거나 삭제하면 `bannerVideoId`가 남아 있어도 2단계로 넘어갑니다.
- 배너를 고르는 화면은 아직 없습니다. 지금은 배너 위 버튼만 두었습니다.

## 3. 화면별 조회 기준

| 화면·기능 | 기준 |
|---|---|
| 팔로잉 피드 | 팔로우한 작성자의 공개 평가, 최초 작성 시각 내림차순, 20개씩 |
| 팔로우 0명인 초기 피드 | 공개 인기 평가로 대체, 우선 좋아요 많은 순으로 제안 |
| 영상 전체 평가 | `videoId` + `visibility == public` |
| 내 평가 | `userId == 내 UID` |
| 프로필 평가 격자(내 프로필) | `userId == 내 UID`, `createdAt` 내림차순. 비공개 평가도 포함 (복합 인덱스 `firestore.indexes.json`) |
| 다른 사용자의 평가 | 해당 `userId` + `visibility == public` |
| 프로필 배너 자동 선택 | `userId` + `visibility == public`, `score` 내림차순 → `createdAt` 내림차순, 1개 (복합 인덱스 `firestore.indexes.json`) |
| 카테고리 인기 평가 | `categoryId` + `visibility == public`, `likeCount` 내림차순 |
| 카테고리 평점순 영상 | `videos.categoryId`, `ratingAverage` 내림차순 |
| 최근 본 영상 | `watchHistory.lastWatchedAt` 내림차순 |
| 나중에 보기 | `watchLater.createdAt` 내림차순 |
| 팔로워·팔로잉 | 해당 관계 ID 조건, `follows.createdAt` 내림차순, 최근 100명 (복합 인덱스 `firestore.indexes.json`) |
| 팔로워·팔로잉 수 (6.2) | `follows`를 `followingId == uid` / `followerId == uid`로 count 조회. `users.followerCount`·`followingCount`는 쓰지 않음 (남의 users 문서를 고칠 권한을 열지 않기 위해) |
| 평가한 영상 목록 (6.1) | `userId` (+ 다른 사람이면 `visibility == public`), `createdAt` 내림차순 → 영상 정보는 `VideoRepository.getVideos`로 한 번에. 별점순은 기기에서 정렬 |
| 다른 사용자 프로필 평가 (6.2) | `userId` + `visibility == public`, `createdAt` 내림차순. 평가 수도 공개 평가만 셈 |
| 새 평가 개수 | 작성자 ID + 공개 + `createdAt > lastCheckedAt` |
| 온보딩 추천 | 선택한 카테고리의 공개 평가 수 기준. `ratings`를 `categoryId in [고른 ID]` + `visibility == public`으로 최대 300개 읽어 작성자별로 세고 많은 순 10명(나 제외). 관심 카테고리는 `users.categoryIds`에 저장(3.3) |

위 조회에 필요한 복합 인덱스는 실제 쿼리 구현 시 `firestore.indexes.json`으로 관리합니다. 팔로잉 수 증가에 따른 조회 분할, 영상·사용자 검색 방식은 기능 구현 단계에서 결정합니다.

## 4. 별도 컬렉션을 만들지 않아도 되는 항목

| 항목 | 처리 방식 |
|---|---|
| Google 로그인·인증 | Firebase Authentication |
| 최근 검색어 | 우선 기기 내부 저장 |
| 피드 | 팔로우 관계를 확인한 뒤 공개 `ratings` 조회 |
| 내가 평가한 영상 | `ratings`에서 내 `userId`로 조회 |
| 다른 사용자의 공개 평가 | 작성자와 공개 여부 조건으로 `ratings` 조회 |
| 프로필 평가 썸네일 | `ratings.videoId`로 `videos` 연결 |
| 새 평가 개수 | `ratingReadStates`와 `ratings.createdAt` 기준 계산 |
| 맞팔로우 표시 | 반대 방향 `follows` 문서 존재 여부 확인 |
| 카테고리 인기 평가 목록 | 카테고리·공개 여부·좋아요 수로 `ratings` 조회 |
| 영상 평균·별점 분포 | `videos`의 집계 필드 사용 |
| YouTube에서 좋아요한 영상 | YouTube 연동 API로 조회 |
| 구독 채널과 해당 영상 | YouTube 연동 API로 조회 |
| 공유 버튼 | 영상 또는 평가 링크 공유 |
| 이용약관·개인정보처리방침 | 정적 문서 |
| 앱 버전 | 앱 버전 정보 |

YouTube의 좋아요 영상과 평가 좋아요는 서로 다른 기능입니다. 연동 API의 결과를 캐시할 필요가 생기면 갱신·삭제 기준과 함께 별도 설계합니다.

2026-11-24 (6.3 YouTube 연동): OAuth 토큰은 Firestore에 저장하지 않고 앱 메모리에서만 씁니다. 구독 채널 새 영상·좋아요 영상은 Firestore에 저장하지 않고 앱 메모리에 30분만 둡니다(`YouTubeLimits.CACHE_MILLIS`). 연동 해제 시 Google 권한 취소를 요청하고 `connected: false`로 덮어씁니다. 출시 때 여러 사용자가 같은 채널 결과를 나눠 쓰는 서버 캐시가 필요하면 그때 컬렉션과 규칙을 추가합니다.

## 제외·미확정 항목

### 이번 구조에서 제외

- `receivedVideos`: 공유받은 영상 버튼 제거에 따라 제외
- `hiddenItems`: 개인 콘텐츠 숨김 기능 제외
- `bookmarks/{ratingId}`: 평가 보관 제외, 영상의 `watchLater`로 통일
- 여러 개의 사용자 리스트
- 사용자별 기본 평가 공개 범위 설정

### 추가 합의가 필요한 항목

- 싫어요: 일부 Figma 설명에는 있으나 현재 카드에는 좋아요만 있어 이번 구조에는 포함하지 않음
- 사용자 차단의 적용 범위와 기존 관계·콘텐츠 처리
- 신고 기능의 이번 구현 포함 여부와 처리 흐름
- 카테고리 영상 카드 전체의 인기 정렬 및 베스트 평가 노출 방식
- 프로필의 최근 평가 정렬을 최초 작성 시각 또는 수정 시각 중 무엇으로 할지
- 구독 채널 공개 기능의 연동 데이터 제공·캐시 방식

## 현재 테스트 코드와의 차이

`CloudFirestoreActivity.addData()`는 연결 확인용으로 `ratings/testRating`에 `videoId`, `score: 4.5`, `comment`만 저장합니다. 화면 생성 시 다시 실행되어 같은 문서를 덮어씁니다.

이 테스트 문서는 위 서비스 스키마에 맞는 평가가 아닙니다. 실제 기능 구현 시에는 1~5점 정수, 작성자 ID, 공개 범위, 시각과 문서 ID 규칙을 적용합니다. 기존 테스트 데이터도 서비스 데이터와 구분해 정리합니다.

## 참고

- [Figma · 평가하기](https://www.figma.com/design/wEfyU89iY8HaVx42LV1ENB/?node-id=95-1599)
- [Figma · 영상 상세](https://www.figma.com/design/wEfyU89iY8HaVx42LV1ENB/?node-id=105-1381)
- [Figma · 온보딩](https://www.figma.com/design/wEfyU89iY8HaVx42LV1ENB/?node-id=191-1383)
- [Figma · 설정](https://www.figma.com/design/wEfyU89iY8HaVx42LV1ENB/?node-id=172-1213)
- [Firestore 데이터 모델](https://firebase.google.com/docs/firestore/data-model)
- [Firestore 필드 접근 제어](https://firebase.google.com/docs/firestore/security/rules-fields)
