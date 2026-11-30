package com.example.viewit.ui.common;

import com.example.viewit.R;
import com.example.viewit.data.model.Rating;

import java.util.Locale;

// 별점을 화면 글자로 바꾸는 공통 함수. 예: stars(4.2) → "★★★★☆", scoreNumber(4.2) → "4.2", roundToTenth(3.64) → 3.6
public final class RatingFormat {

    private static final String FILLED = "★";
    private static final String EMPTY = "☆";

    private RatingFormat() {
    }

    // 0.5~5.0점을 별 다섯 개 글자로(반올림). 범위를 벗어나면 0~5 사이로 맞춘다
    public static String stars(double score) {
        double clamped = Math.max(0.0, Math.min(Rating.MAX_SCORE, score));
        int filled = (int) Math.round(clamped);
        StringBuilder builder = new StringBuilder();
        for (int i = 1; i <= Rating.MAX_SCORE; i++) {
            builder.append(i <= filled ? FILLED : EMPTY);
        }
        return builder.toString();
    }

    // 개인·기준 별점 숫자 (소수 첫째 자리). 예: 4.2 → "4.2", 4.0 → "4.0"
    public static String scoreNumber(double score) {
        return String.format(Locale.US, "%.1f", roundToTenth(score));
    }

    // 평균 별점을 0.1 단위로 반올림해 0~5 사이로. 예: 3.64 → 3.6, 4.25 → 4.3
    // 별 모양으로 보여 줄 때는 StarRatingView.setRating(평균)을 쓴다
    public static double roundToTenth(double average) {
        double rounded = Math.round(average * 10) / 10.0;
        return Math.max(0, Math.min(Rating.MAX_SCORE, rounded));
    }

    // 평균 별점 숫자. 평가가 없으면 "—"
    public static String averageText(double average, long count) {
        if (count <= 0) {
            return "—";
        }
        return String.format(Locale.US, "%.1f", average);
    }

    // 별점 문구 리소스 ID. 예: 4.2 → R.string.rating_label_4 ("좋아요"). 범위 밖이면 0
    public static int labelRes(double score) {
        if (!Rating.isValidScore(score)) {
            return 0;
        }
        if (score < 1.5) {
            return R.string.rating_label_1;
        }
        if (score < 2.5) {
            return R.string.rating_label_2;
        }
        if (score < 3.5) {
            return R.string.rating_label_3;
        }
        if (score < 4.5) {
            return R.string.rating_label_4;
        }
        return R.string.rating_label_5;
    }
}
