package com.example.viewit.ui.common;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.R;
import com.example.viewit.data.model.Rating;

import java.util.Map;

// YouTube 카테고리 ID별 세부 평가 기준 3개 (c1, c2, c3).
// 목록에 없는 카테고리나 null은 기본 기준(재미·정보·완성도)을 사용한다.
public final class RatingCriteriaCatalog {

    private static final int[] DEFAULT_LABELS = {
            R.string.criteria_fun,
            R.string.criteria_info,
            R.string.criteria_quality
    };

    private RatingCriteriaCatalog() {
    }

    @NonNull
    public static int[] labelsFor(@Nullable String categoryId) {
        if (categoryId == null) {
            return DEFAULT_LABELS;
        }
        switch (categoryId.trim()) {
            case "20": // 게임
                return new int[] { R.string.criteria_fun, R.string.criteria_originality, R.string.criteria_visuals };
            case "1": // 영화·애니메이션
                return new int[] { R.string.criteria_story, R.string.criteria_direction, R.string.criteria_visuals };
            case "10": // 음악
                return new int[] { R.string.criteria_melody, R.string.criteria_lyrics, R.string.criteria_performance };
            case "15": // 동물
                return new int[] { R.string.criteria_cuteness, R.string.criteria_healing, R.string.criteria_visuals };
            case "17": // 스포츠
                return new int[] { R.string.criteria_thrill, R.string.criteria_commentary, R.string.criteria_highlights };
            case "19": // 여행·이벤트
                return new int[] { R.string.criteria_sights, R.string.criteria_info, R.string.criteria_visuals };
            case "22": // 인물·블로그
                return new int[] { R.string.criteria_empathy, R.string.criteria_sincerity, R.string.criteria_fun };
            case "23": // 코미디
                return new int[] { R.string.criteria_laughter, R.string.criteria_originality, R.string.criteria_editing };
            case "24": // 엔터테인먼트
                return new int[] { R.string.criteria_fun, R.string.criteria_cast, R.string.criteria_editing };
            case "26": // 노하우·스타일
                return new int[] { R.string.criteria_practicality, R.string.criteria_easy_to_follow, R.string.criteria_info };
            case "27": // 교육
                return new int[] { R.string.criteria_clarity, R.string.criteria_accuracy, R.string.criteria_usefulness };
            case "28": // 과학기술
                return new int[] { R.string.criteria_accuracy, R.string.criteria_clarity, R.string.criteria_interest };
            case "2": // 자동차
                return new int[] { R.string.criteria_info, R.string.criteria_trust, R.string.criteria_visuals };
            case "25": // 뉴스·정치
                return new int[] { R.string.criteria_accuracy, R.string.criteria_fairness, R.string.criteria_clarity };
            default:
                return DEFAULT_LABELS;
        }
    }

    // 예: "재미 4.5 · 독창성 3.0 · 영상미 5.0". 세부 기준이 없거나 유효하지 않으면 빈 문자열.
    @NonNull
    public static String formatCriteriaLine(@NonNull Context context,
                                            @Nullable String categoryId,
                                            @Nullable Map<String, Double> criteria) {
        if (criteria == null || !Rating.isValidCriteria(criteria)) {
            return "";
        }
        int[] labels = labelsFor(categoryId);
        Double v1 = criteria.get(Rating.CRITERION_1);
        Double v2 = criteria.get(Rating.CRITERION_2);
        Double v3 = criteria.get(Rating.CRITERION_3);
        if (v1 == null || v2 == null || v3 == null) {
            return "";
        }
        return context.getString(
                R.string.rating_criteria_line,
                context.getString(labels[0]), RatingFormat.scoreNumber(v1),
                context.getString(labels[1]), RatingFormat.scoreNumber(v2),
                context.getString(labels[2]), RatingFormat.scoreNumber(v3));
    }
}
