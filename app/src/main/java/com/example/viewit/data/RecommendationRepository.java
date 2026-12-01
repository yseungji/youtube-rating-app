package com.example.viewit.data;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.example.viewit.data.model.Video;
import com.example.viewit.data.youtube.YouTubeApi;
import com.example.viewit.data.youtube.YouTubeException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

// 카테고리 "추천": 내 성향(선호 태그·자주 평가하는 카테고리)에 맞춰 인기 영상을 다시 줄 세운다.
// - 후보: 한국 인기 차트(전체) + 내가 자주 평가하는 카테고리 2개의 인기 차트 (차트마다 30개, 1유닛씩)
// - 점수: 영상의 #해시태그가 내 선호 태그와 겹치면 그 태그 비중만큼, 내가 자주 평가하는 카테고리면 그 비율의 절반만큼
// - 이미 평가한 영상과 관심 없음으로 숨긴 영상·채널은 뺀다
// - 성향이 아직 없으면(평가가 적음) 인기 차트 순서 그대로
// 검색(search.list, 100유닛)은 쓰지 않는다. 해시태그는 50개마다 1유닛, 앱 실행 중 메모리에 둔다.
public class RecommendationRepository {

    private static final int TOP_CATEGORIES = 2;
    private static final int MAX_RESULTS = 50;

    public interface Callback {
        void onLoaded(@NonNull List<Video> videos, boolean personalized);

        void onError(@NonNull Exception error);
    }

    private final TasteRepository tasteRepository = new TasteRepository();
    private final HiddenContentRepository hiddenRepository = new HiddenContentRepository();

    // categoryId가 null("전체")이면 전체 + 자주 평가하는 카테고리 2개의 인기 차트에서, 아니면 그 카테고리 인기 차트에서 고른다
    public void load(@NonNull String myUid, String categoryId, @NonNull Callback callback) {
        hiddenRepository.ensureLoaded().addOnCompleteListener(h ->
            tasteRepository.load(myUid, null, new TasteRepository.Callback() {
                @Override
                public void onLoaded(@NonNull TasteRepository.Taste taste) {
                    loadCandidates(taste, categoryId, callback);
                }

                @Override
                public void onError(@NonNull Exception error) {
                    loadCandidates(new TasteRepository.Taste(), categoryId, callback);   // 성향 없이 인기순
                }
            }));
    }

    private void loadCandidates(TasteRepository.Taste taste, String categoryId, Callback callback) {
        List<String> categories = new ArrayList<>();
        if (categoryId != null) {
            categories.add(categoryId);
        } else {
            categories.add(null);   // 전체 인기 차트
            for (int i = 0; i < taste.categories.size() && i < TOP_CATEGORIES; i++) {
                categories.add(taste.categories.get(i).key);
            }
        }
        Map<String, Video> candidates = new LinkedHashMap<>();   // 차트 순서를 지킨다
        AtomicInteger remaining = new AtomicInteger(categories.size());
        Exception[] firstError = new Exception[1];
        for (String chartCategory : categories) {
            YouTubeApi.getInstance().fetchPopularVideos(chartCategory, null, new YouTubeApi.Callback<YouTubeApi.PopularPage>() {
                @Override
                public void onSuccess(YouTubeApi.PopularPage page) {
                    synchronized (candidates) {
                        for (Video v : page.videos) {
                            if (!candidates.containsKey(v.getVideoId())) candidates.put(v.getVideoId(), v);
                        }
                    }
                    if (remaining.decrementAndGet() == 0) rank(taste, new ArrayList<>(candidates.values()), firstError[0], callback);
                }

                @Override
                public void onError(YouTubeException error) {
                    if (firstError[0] == null) firstError[0] = error;
                    if (remaining.decrementAndGet() == 0) rank(taste, new ArrayList<>(candidates.values()), firstError[0], callback);
                }
            });
        }
    }

    private void rank(TasteRepository.Taste taste, List<Video> candidates, Exception error, Callback callback) {
        if (candidates.isEmpty()) {
            callback.onError(error != null ? error : new IllegalStateException("no candidates"));
            return;
        }
        List<Video> pool = new ArrayList<>();
        for (Video v : HiddenContentRepository.filter(candidates)) {
            if (!taste.ratedVideoIds.contains(v.getVideoId())) pool.add(v);
        }
        boolean hasTaste = !taste.tags.isEmpty() || !taste.categories.isEmpty();
        if (!hasTaste || pool.isEmpty()) {
            callback.onLoaded(limit(pool), false);
            return;
        }
        Map<String, Integer> tagWeights = new HashMap<>();
        for (TasteRepository.Share s : taste.tags) tagWeights.put(s.key.toLowerCase(Locale.ROOT), s.percent);
        Map<String, Integer> categoryWeights = new HashMap<>();
        for (TasteRepository.Share s : taste.categories) categoryWeights.put(s.key, s.percent);

        List<String> ids = new ArrayList<>();
        for (Video v : pool) ids.add(v.getVideoId());
        Runnable[] finish = new Runnable[1];
        Map<String, List<String>> hashtags = new HashMap<>();
        finish[0] = () -> {
            Map<String, Integer> scores = new HashMap<>();
            for (Video v : pool) {
                int score = 0;
                List<String> tags = hashtags.get(v.getVideoId());
                if (tags != null) {
                    for (String raw : tags) {
                        String key = (raw.startsWith("#") ? raw.substring(1) : raw).toLowerCase(Locale.ROOT);
                        Integer w = tagWeights.get(key);
                        if (w != null) score += w;
                    }
                }
                if (!TextUtils.isEmpty(v.getCategoryId())) {
                    Integer c = categoryWeights.get(v.getCategoryId());
                    if (c != null) score += c / 2;
                }
                scores.put(v.getVideoId(), score);
            }
            List<Video> sorted = new ArrayList<>(pool);
            // 점수 높은 순, 같으면 인기 차트 순서 (sort는 안정 정렬)
            sorted.sort((a, b) -> scores.get(b.getVideoId()) - scores.get(a.getVideoId()));
            callback.onLoaded(limit(sorted), true);
        };
        if (tagWeights.isEmpty()) {
            finish[0].run();   // 태그가 없으면 카테고리만으로
            return;
        }
        YouTubeApi.getInstance().fetchHashtags(ids, new YouTubeApi.Callback<Map<String, List<String>>>() {
            @Override
            public void onSuccess(Map<String, List<String>> result) {
                hashtags.putAll(result);
                finish[0].run();
            }

            @Override
            public void onError(YouTubeException e) {
                finish[0].run();   // 태그 없이 카테고리만으로
            }
        });
    }

    private static List<Video> limit(List<Video> list) {
        return list.size() > MAX_RESULTS ? new ArrayList<>(list.subList(0, MAX_RESULTS)) : list;
    }
}
