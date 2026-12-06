package com.example.viewit.data;

import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.Rating;
import com.example.viewit.data.model.Video;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 프로필 "성향" 탭: 한 사람의 공개 평가로 평가 성향을 계산한다.
// - 평균 별점·평가 수·별점 분포
// - 자주 평가하는 카테고리 3개 (비율)
// - 좋아하는 채널 3개 (4점 이상 준 영상이 많은 채널, 저장된 영상 정보로 찾음 → YouTube 사용량 0.
//   화면의 채널 카드가 사진·구독자 수를 채널마다 1유닛으로 받는다)
// - 나와 취향 일치도 (다른 사람 프로필일 때): 둘 다 평가한 영상의 별점 차이로 계산
// - 선호 태그 (공개 평가 10개 이상): 평가한 영상에 업로더가 쓴 #해시태그를 별점으로 가중해 많은 순 12개
//   (YouTube에서 50개마다 1유닛으로 받고, 앱이 켜져 있는 동안 메모리에 둔다)
public class TasteRepository {

    private static final int MAX_RATINGS = 500;
    private static final int TOP = 3;
    public static final int LIKED_SCORE = 4;
    public static final int MIN_RATINGS_FOR_TAGS = 10;
    private static final int MAX_TAGS = 12;
    private static final int MAX_TAG_VIDEOS = 150;   // 태그를 볼 영상 수 (최근 것부터, 3유닛)
    // 어느 영상에나 붙는 태그는 성향을 말해 주지 않아서 뺀다
    private static final java.util.Set<String> IGNORED_TAGS = new java.util.HashSet<>(java.util.Arrays.asList(
        "shorts", "short", "쇼츠", "youtube", "유튜브", "youtubeshorts", "fyp", "viral", "trending", "추천", "인기"));

    // 이름(카테고리 ID 또는 채널 이름)과 개수·비율
    public static class Share {
        public final String key;
        public final int count;
        public final int percent;

        Share(String key, int count, int percent) {
            this.key = key;
            this.count = count;
            this.percent = percent;
        }
    }

    public static class Taste {
        public int count;                                     // 공개 평가 수
        public double average;                                // 평균 별점
        public final Map<String, Long> distribution = new HashMap<>();   // s1~s5
        public final List<Share> categories = new ArrayList<>();         // key = YouTube 카테고리 ID
        public final List<Share> channels = new ArrayList<>();           // key = 채널 ID (채널 카드 사진·구독자 수를 받을 때 씀)
        public final Map<String, String> channelTitles = new HashMap<>(); // 채널 ID → 채널 이름
        public int commonCount;                               // 나와 같이 평가한 영상 수 (내 프로필이면 0)
        public int matchPercent = -1;                         // 나와 취향 일치도 0~100, 같이 평가한 영상이 없으면 -1
        public final List<Share> tags = new ArrayList<>();    // 선호 태그 (key = "#" 뗀 태그, percent = 가장 큰 것 대비)
        public final java.util.Set<String> ratedVideoIds = new java.util.HashSet<>();   // 공개 평가한 영상 (추천에서 뺄 것)
    }

    public interface Callback {
        void onLoaded(@NonNull Taste taste);

        void onError(@NonNull Exception error);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final VideoRepository videoRepository = new VideoRepository();

    // viewerUid가 null이거나 ownerUid와 같으면 일치도는 계산하지 않는다
    public void load(@NonNull String ownerUid, @Nullable String viewerUid, @NonNull Callback callback) {
        Task<QuerySnapshot> ownerTask = db.collection(FirestorePaths.RATINGS)
            .whereEqualTo("userId", ownerUid)
            .whereEqualTo("visibility", Rating.VISIBILITY_PUBLIC)
            .limit(MAX_RATINGS)
            .get();
        boolean withMatch = viewerUid != null && !viewerUid.equals(ownerUid);
        Task<QuerySnapshot> viewerTask = withMatch
            ? db.collection(FirestorePaths.RATINGS).whereEqualTo("userId", viewerUid).limit(MAX_RATINGS).get()
            : Tasks.forResult(null);

        Tasks.whenAllComplete(ownerTask, viewerTask).addOnCompleteListener(done -> {
            if (!ownerTask.isSuccessful()) {
                callback.onError(ownerTask.getException() != null ? ownerTask.getException()
                    : new IllegalStateException("ratings load failed"));
                return;
            }
            List<Rating> ratings = toRatings(ownerTask.getResult());
            Taste taste = new Taste();
            fillStats(taste, ratings);
            for (Rating r : ratings) taste.ratedVideoIds.add(r.getVideoId());
            fillCategories(taste, ratings);
            if (withMatch && viewerTask.isSuccessful() && viewerTask.getResult() != null) {
                fillMatch(taste, ratings, toRatings(viewerTask.getResult()));
            }
            fillChannels(taste, ratings, () -> fillTags(taste, ratings, () -> callback.onLoaded(taste)));
        });
    }

    private static List<Rating> toRatings(QuerySnapshot result) {
        List<Rating> list = new ArrayList<>();
        for (DocumentSnapshot doc : result.getDocuments()) {
            Rating rating = doc.toObject(Rating.class);
            // 2026-11-30(#65): 점수가 0.5~5.0 소수(0.1 단위)로 바뀌었다
            if (rating != null && Rating.isValidScore(rating.getScore())) list.add(rating);
        }
        return list;
    }

    private static void fillStats(Taste taste, List<Rating> ratings) {
        double sum = 0;
        for (int bucket = Rating.MIN_BUCKET; bucket <= Rating.MAX_SCORE; bucket++) {
            taste.distribution.put(Video.distributionKey(bucket), 0L);
        }
        for (Rating r : ratings) {
            sum += r.getScore();
            // 분포 막대는 영상 상세와 같은 구간 (0.5~1.9 → 1, …, 5.0 → 5)
            String key = Video.distributionKey(Rating.distributionBucket(r.getScore()));
            taste.distribution.put(key, taste.distribution.get(key) + 1);
        }
        taste.count = ratings.size();
        taste.average = ratings.isEmpty() ? 0 : Rating.roundToTenth(sum / ratings.size());
    }

    private static void fillCategories(Taste taste, List<Rating> ratings) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Rating r : ratings) {
            if (TextUtils.isEmpty(r.getCategoryId())) continue;
            counts.put(r.getCategoryId(), counts.getOrDefault(r.getCategoryId(), 0) + 1);
        }
        taste.categories.addAll(top(counts, ratings.size()));
    }

    // 일치도 = 100 - (같이 평가한 영상의 평균 별점 차이 ÷ 최대 차이(5.0 - 0.5 = 4.5) × 100)
    private static void fillMatch(Taste taste, List<Rating> owner, List<Rating> viewer) {
        Map<String, Double> mine = new HashMap<>();
        for (Rating r : viewer) mine.put(r.getVideoId(), r.getScore());
        double diffSum = 0;
        int common = 0;
        for (Rating r : owner) {
            Double my = mine.get(r.getVideoId());
            if (my == null) continue;
            diffSum += Math.abs(my - r.getScore());
            common++;
        }
        taste.commonCount = common;
        if (common > 0) {
            double maxDiff = Rating.MAX_SCORE - Rating.MIN_SCORE;
            taste.matchPercent = (int) Math.round(100 - (diffSum / common) / maxDiff * 100);
        }
    }

    // 4점 이상 준 영상의 채널을 센다. 채널 정보는 Firestore에 저장된 영상 정보에서 (없는 영상은 건너뜀)
    // 2026-12-06(장주원): 채널 카드에 사진·구독자 수를 띄우려고 채널 ID로 센다. 이름은 channelTitles에
    private void fillChannels(Taste taste, List<Rating> ratings, Runnable next) {
        List<String> liked = new ArrayList<>();
        for (Rating r : ratings) {
            if (r.getScore() >= LIKED_SCORE) liked.add(r.getVideoId());
        }
        if (liked.isEmpty()) {
            next.run();
            return;
        }
        videoRepository.getSavedVideos(liked, new VideoRepository.Callback<Map<String, Video>>() {
            @Override
            public void onSuccess(Map<String, Video> saved) {
                Map<String, Integer> counts = new LinkedHashMap<>();
                for (String id : liked) {
                    Video v = saved.get(id);
                    if (v == null || TextUtils.isEmpty(v.getChannelId()) || TextUtils.isEmpty(v.getChannelTitle())) continue;
                    counts.put(v.getChannelId(), counts.getOrDefault(v.getChannelId(), 0) + 1);
                    taste.channelTitles.put(v.getChannelId(), v.getChannelTitle());
                }
                taste.channels.addAll(top(counts, liked.size()));
                next.run();
            }

            @Override
            public void onError(@NonNull Exception error) {
                next.run();   // 채널만 빼고 보여 준다
            }
        });
    }

    // 선호 태그: 영상마다 (별점 - 2)만큼 그 영상의 해시태그에 점수를 더한다 (5.0=3, 4.5=2.5, 3.0=1, 3점 미만=0)
    private void fillTags(Taste taste, List<Rating> ratings, Runnable next) {
        if (ratings.size() < MIN_RATINGS_FOR_TAGS) {
            next.run();
            return;
        }
        List<Rating> recent = new ArrayList<>(ratings);
        recent.sort((a, b) -> {
            if (a.getCreatedAt() == null || b.getCreatedAt() == null) return 0;
            return b.getCreatedAt().compareTo(a.getCreatedAt());
        });
        if (recent.size() > MAX_TAG_VIDEOS) recent = recent.subList(0, MAX_TAG_VIDEOS);
        Map<String, Double> scores = new HashMap<>();
        List<String> ids = new ArrayList<>();
        for (Rating r : recent) {
            if (r.getScore() >= 3.0) {
                scores.put(r.getVideoId(), r.getScore() - 2);
                ids.add(r.getVideoId());
            }
        }
        if (ids.isEmpty()) {
            next.run();
            return;
        }
        com.example.viewit.data.youtube.YouTubeApi.getInstance().fetchHashtags(ids,
            new com.example.viewit.data.youtube.YouTubeApi.Callback<Map<String, List<String>>>() {
                @Override
                public void onSuccess(Map<String, List<String>> byVideo) {
                    Map<String, Double> weights = new LinkedHashMap<>();
                    Map<String, String> display = new HashMap<>();   // 같은 태그의 대소문자 다른 표기 → 처음 본 표기
                    for (Map.Entry<String, List<String>> e : byVideo.entrySet()) {
                        Double weight = scores.get(e.getKey());
                        if (weight == null) continue;
                        for (String raw : e.getValue()) {
                            String tag = raw.startsWith("#") ? raw.substring(1) : raw;
                            String key = tag.toLowerCase(java.util.Locale.ROOT);
                            if (tag.isEmpty() || IGNORED_TAGS.contains(key)) continue;
                            if (!display.containsKey(key)) display.put(key, tag);
                            weights.put(key, weights.getOrDefault(key, 0.0) + weight);
                        }
                    }
                    List<Map.Entry<String, Double>> entries = new ArrayList<>(weights.entrySet());
                    entries.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
                    double max = entries.isEmpty() ? 1 : entries.get(0).getValue();
                    for (int i = 0; i < entries.size() && i < MAX_TAGS; i++) {
                        Map.Entry<String, Double> e = entries.get(i);
                        taste.tags.add(new Share(display.get(e.getKey()), (int) Math.round(e.getValue()),
                            (int) Math.round(e.getValue() * 100 / max)));
                    }
                    next.run();
                }

                @Override
                public void onError(com.example.viewit.data.youtube.YouTubeException error) {
                    next.run();   // 태그만 빼고 보여 준다 (할당량 초과 등)
                }
            });
    }

    // 많은 순으로 TOP개 (같으면 먼저 나온 순)
    private static List<Share> top(Map<String, Integer> counts, int total) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> b.getValue() - a.getValue());
        List<Share> list = new ArrayList<>();
        for (int i = 0; i < entries.size() && i < TOP; i++) {
            Map.Entry<String, Integer> e = entries.get(i);
            int percent = total == 0 ? 0 : Math.round(e.getValue() * 100f / total);
            list.add(new Share(e.getKey(), e.getValue(), percent));
        }
        return list;
    }
}
