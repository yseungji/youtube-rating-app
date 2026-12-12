package com.example.viewit.ui.common;

import android.content.Context;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.viewit.R;
import com.example.viewit.data.model.Rating;

// 별 다섯 개를 눌러 0.5~5.0점(0.5점 단위)을 고르는 입력.
// 별의 왼쪽 절반을 누르면 x.5점, 오른쪽 절반을 누르면 x.0점이며, 가로 드래그로도 조절할 수 있다.
public class StarRatingInputView extends LinearLayout {

    // 별점이 바뀔 때 알림
    public interface OnScoreChangeListener {
        void onScoreChanged(double score);
    }

    private static final int STAR_TOUCH_WIDTH_DP = 34;   // 별 5개 = 170dp (기준 라벨·점수와 한 줄 배치)
    private static final int STAR_TOUCH_HEIGHT_DP = 36;
    private static final int STAR_PADDING_DP = 5;        // 별 아이콘 크기 = 24dp
    private static final int FULL_LEVEL = 10000;

    private final ImageView[] stars = new ImageView[Rating.MAX_SCORE];
    private final ClipDrawable[] starClips = new ClipDrawable[Rating.MAX_SCORE];
    private final int touchSlop;
    private double score;                                // 0이면 아직 고르지 않음
    private float downX;
    private float downY;
    private boolean draggingHorizontal;
    @Nullable
    private OnScoreChangeListener listener;

    public StarRatingInputView(Context context) {
        this(context, null);
    }

    public StarRatingInputView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        int width = dp(STAR_TOUCH_WIDTH_DP);
        int height = dp(STAR_TOUCH_HEIGHT_DP);
        int padding = dp(STAR_PADDING_DP);
        for (int i = 0; i < stars.length; i++) {
            ImageView star = new ImageView(context);
            // 별마다 독립된 Drawable/ClipDrawable을 만들어 리소스 캐시(ConstantState)로
            // 다른 별이나 이전 화면의 채움 레벨이 새 별에 남지 않도록 한다.
            Drawable empty = ContextCompat.getDrawable(context, R.drawable.ic_star_empty);
            Drawable filled = ContextCompat.getDrawable(context, R.drawable.ic_star_filled);
            if (empty != null && filled != null) {
                Drawable emptyCopy = empty.mutate();
                Drawable filledCopy = filled.mutate();
                filledCopy.setLevel(0);
                ClipDrawable clip = new ClipDrawable(filledCopy, Gravity.START, ClipDrawable.HORIZONTAL);
                clip.setLevel(0);
                star.setImageDrawable(new LayerDrawable(new Drawable[] { emptyCopy, clip }));
                starClips[i] = clip;
            }
            star.setPadding(padding, padding, padding, padding);
            star.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(star, new LayoutParams(width, height));
            stars[i] = star;
        }
        updateStars();
    }

    public double getScore() {
        return score;
    }

    // 코드에서 별점을 정할 때 (저장된 평가 불러오기 등). 리스너는 부르지 않는다. 0은 미선택.
    public void setScore(double score) {
        if (score <= 0.0 || Double.isNaN(score) || Double.isInfinite(score)) {
            this.score = 0.0;
        } else {
            this.score = Rating.roundToHalf(score);
        }
        updateStars();
    }

    public void setOnScoreChangeListener(@Nullable OnScoreChangeListener listener) {
        this.listener = listener;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            draggingHorizontal = false;
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            float dx = Math.abs(event.getX() - downX);
            float dy = Math.abs(event.getY() - downY);
            if (!draggingHorizontal && dx > touchSlop && dx > dy) {
                draggingHorizontal = true;
                ViewParent parent = getParent();
                if (parent != null) {
                    parent.requestDisallowInterceptTouchEvent(true);
                }
            }
            if (draggingHorizontal) {
                setScoreFromUser(scoreForX(event.getX()));
            }
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            setScoreFromUser(scoreForX(event.getX()));
            draggingHorizontal = false;
            performClick();
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            draggingHorizontal = false;
            return false;
        }
        return super.onTouchEvent(event);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private double scoreForX(float x) {
        int contentWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        if (contentWidth <= 0) {
            return Rating.MIN_SCORE;
        }
        double relativeX = x - getPaddingLeft();
        double starWidth = contentWidth / (double) Rating.MAX_SCORE;
        int halfSteps = (int) Math.ceil((relativeX / starWidth) * 2.0);
        int clampedSteps = Math.max(1, Math.min(Rating.MAX_SCORE * 2, halfSteps));
        return clampedSteps * 0.5;
    }

    private void setScoreFromUser(double newScore) {
        double previous = this.score;
        setScore(newScore);
        if (listener != null && Math.abs(previous - this.score) > 1e-6) {
            listener.onScoreChanged(this.score);
        }
    }

    private void updateStars() {
        for (int i = 0; i < stars.length; i++) {
            double fill = Math.max(0.0, Math.min(1.0, score - i));
            int level = (int) Math.round(fill * FULL_LEVEL);
            if (starClips[i] != null) {
                starClips[i].setLevel(level);
                stars[i].invalidate();
            }
        }
        if (score > 0.0) {
            setContentDescription(getContext().getString(
                    R.string.rating_star_description, RatingFormat.scoreNumber(score)));
        } else {
            setContentDescription(getContext().getString(R.string.rating_criteria_unset));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
