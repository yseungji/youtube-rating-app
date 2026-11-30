package com.example.viewit.ui.common;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.viewit.R;
import com.example.viewit.data.model.Rating;
import com.example.viewit.databinding.ViewRatingPanelBinding;

import java.util.HashMap;
import java.util.Map;

// 영상 상세의 평가 입력 (Figma UI4/RatingPanel):
// 카테고리별 세부 기준 3개(0.5점 단위) + 최종 평균 별점(0.1점 단위) + 한줄평 + 공개 범위 + 버튼.
// 저장된 평가를 보여줄 때는 setSaved(true)로 안내 문구와 버튼이 "평가 수정"으로 바뀐다.
public class RatingPanelView extends LinearLayout {

    private final ViewRatingPanelBinding binding;
    private final StarRatingInputView[] criterionStars;
    private final TextView[] criterionLabels;
    private final TextView[] criterionScoreTexts;
    @Nullable
    private StarRatingInputView.OnScoreChangeListener scoreListener;

    public RatingPanelView(Context context) {
        this(context, null);
    }

    public RatingPanelView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(VERTICAL);
        binding = ViewRatingPanelBinding.inflate(LayoutInflater.from(context), this);

        criterionStars = new StarRatingInputView[] {
                binding.ratingPanelCriterion1Stars,
                binding.ratingPanelCriterion2Stars,
                binding.ratingPanelCriterion3Stars
        };
        criterionLabels = new TextView[] {
                binding.ratingPanelCriterion1Label,
                binding.ratingPanelCriterion2Label,
                binding.ratingPanelCriterion3Label
        };
        criterionScoreTexts = new TextView[] {
                binding.ratingPanelCriterion1Score,
                binding.ratingPanelCriterion2Score,
                binding.ratingPanelCriterion3Score
        };

        for (StarRatingInputView starInput : criterionStars) {
            starInput.setOnScoreChangeListener(new StarRatingInputView.OnScoreChangeListener() {
                @Override
                public void onScoreChanged(double ignored) {
                    updateScoreSummary();
                    if (scoreListener != null) {
                        scoreListener.onScoreChanged(getScore());
                    }
                }
            });
        }
        setCategoryId(null);
        updateScoreSummary();
    }

    // 영상 카테고리에 맞는 세부 기준 3개 이름을 표시한다.
    public void setCategoryId(@Nullable String categoryId) {
        int[] labels = RatingCriteriaCatalog.labelsFor(categoryId);
        for (int i = 0; i < criterionLabels.length && i < labels.length; i++) {
            criterionLabels[i].setText(labels[i]);
        }
    }

    // 세 기준을 모두 골랐을 때 평균(0.1 단위), 하나라도 비었으면 0.0
    public double getScore() {
        return Rating.averageCriteria(
                criterionStars[0].getScore(),
                criterionStars[1].getScore(),
                criterionStars[2].getScore());
    }

    // 세 기준을 모두 골랐을 때 {c1, c2, c3} 맵을 반환한다. 하나라도 비었으면 null.
    @Nullable
    public Map<String, Double> getCriteria() {
        double c1 = criterionStars[0].getScore();
        double c2 = criterionStars[1].getScore();
        double c3 = criterionStars[2].getScore();
        if (!Rating.isValidCriterionScore(c1)
                || !Rating.isValidCriterionScore(c2)
                || !Rating.isValidCriterionScore(c3)) {
            return null;
        }
        Map<String, Double> map = new HashMap<>();
        map.put(Rating.CRITERION_1, c1);
        map.put(Rating.CRITERION_2, c2);
        map.put(Rating.CRITERION_3, c3);
        return map;
    }

    // 화면 회전 등 임시 저장용: 아직 안 고른 기준은 0.0으로 반환한다.
    @NonNull
    public double[] getCriteriaValues() {
        return new double[] {
                criterionStars[0].getScore(),
                criterionStars[1].getScore(),
                criterionStars[2].getScore()
        };
    }

    public void setCriteriaValues(double c1, double c2, double c3) {
        criterionStars[0].setScore(c1);
        criterionStars[1].setScore(c2);
        criterionStars[2].setScore(c3);
        updateScoreSummary();
    }

    // 저장된 평가 불러오기: 세부 기준이 있으면 그대로 채우고, 예전 정수 평가(criteria 없음)면 세 기준을 같은 점수로 채운다.
    public void setScoreAndCriteria(double score, @Nullable Map<String, Double> criteria) {
        if (criteria != null && Rating.isValidCriteria(criteria)) {
            Double c1 = criteria.get(Rating.CRITERION_1);
            Double c2 = criteria.get(Rating.CRITERION_2);
            Double c3 = criteria.get(Rating.CRITERION_3);
            setCriteriaValues(
                    c1 != null ? c1 : 0.0,
                    c2 != null ? c2 : 0.0,
                    c3 != null ? c3 : 0.0);
        } else if (Rating.isValidScore(score)) {
            double initial = Rating.roundToHalf(score);
            setCriteriaValues(initial, initial, initial);
        } else {
            setCriteriaValues(0.0, 0.0, 0.0);
        }
    }

    // 단일 점수로 초기화 (0이면 미선택)
    public void setScore(double score) {
        setScoreAndCriteria(score, null);
    }

    public String getComment() {
        return binding.ratingPanelComment.getText().toString().trim();
    }

    public void setComment(@Nullable String comment) {
        binding.ratingPanelComment.setText(comment == null ? "" : comment);
    }

    // 평가 공개 범위: Rating.VISIBILITY_PUBLIC 또는 Rating.VISIBILITY_PRIVATE
    // (View.getVisibility와 겹치지 않도록 이름에 Rating을 붙인다)
    public String getRatingVisibility() {
        int checked = binding.ratingPanelVisibility.visibilityGroup.getCheckedChipId();
        return checked == R.id.visibility_private ? Rating.VISIBILITY_PRIVATE : Rating.VISIBILITY_PUBLIC;
    }

    public void setRatingVisibility(String visibility) {
        int chipId = Rating.VISIBILITY_PRIVATE.equals(visibility) ? R.id.visibility_private : R.id.visibility_public;
        binding.ratingPanelVisibility.visibilityGroup.check(chipId);
    }

    // true: 이미 저장된 평가("내 평가가 저장됐어요." / "평가 수정"), false: 새로 쓰는 중
    public void setSaved(boolean saved) {
        binding.ratingPanelHint.setText(saved ? R.string.rating_panel_hint_saved : R.string.rating_panel_hint_editing);
        binding.ratingPanelSave.setText(saved ? R.string.rating_update : R.string.rating_save);
    }

    public void setOnScoreChangeListener(@Nullable StarRatingInputView.OnScoreChangeListener listener) {
        scoreListener = listener;
    }

    public void setOnSaveClickListener(@Nullable View.OnClickListener listener) {
        binding.ratingPanelSave.setOnClickListener(listener);
    }

    public void setOnWatchLaterClickListener(@Nullable View.OnClickListener listener) {
        binding.ratingPanelWatchLater.setOnClickListener(listener);
    }

    // 기준별 숫자와 최종 평균(0.1 단위)을 갱신하고, 세 기준을 모두 골랐을 때만 저장 버튼을 켠다.
    private void updateScoreSummary() {
        Context context = getContext();
        for (int i = 0; i < criterionStars.length; i++) {
            double value = criterionStars[i].getScore();
            if (Rating.isValidCriterionScore(value)) {
                criterionScoreTexts[i].setText(RatingFormat.scoreNumber(value));
            } else {
                criterionScoreTexts[i].setText(R.string.rating_criteria_unset);
            }
        }
        double finalScore = getScore();
        boolean valid = Rating.isValidScore(finalScore);
        binding.ratingPanelFinalStars.setRating(valid ? finalScore : 0.0);
        if (valid) {
            String label = context.getString(RatingFormat.labelRes(finalScore));
            binding.ratingPanelScoreLabel.setText(context.getString(
                    R.string.rating_score_with_label, RatingFormat.scoreNumber(finalScore), label));
            binding.ratingPanelScoreLabel.setTextColor(ContextCompat.getColor(context, R.color.positive));
        } else {
            binding.ratingPanelScoreLabel.setText(R.string.rating_panel_criteria_incomplete);
            binding.ratingPanelScoreLabel.setTextColor(ContextCompat.getColor(context, R.color.text_secondary));
        }
        binding.ratingPanelSave.setEnabled(valid);
    }
}
