package com.example.viewit.ui.common;

import android.content.Context;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.viewit.R;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

// 태그 구름 (프로필 성향 탭의 선호 태그).
// - 많이 언급된 순서(순위)대로 글자 크기가 작아진다. 1등이 가장 크고, 위 3개는 굵게
// - 1등을 가운데 줄 한가운데에 두고, 다음 태그들을 좌우로 번갈아 붙인다.
//   가운데 줄이 차면 그 위·아래 줄을 번갈아 채워서, 큰 태그는 가운데에 작은 태그는 바깥에 모인다
// - 태그마다 위아래·좌우로 조금씩 흩어 구름처럼 보이게 한다 (같은 태그 목록이면 늘 같은 모양)
public class TagCloudView extends ViewGroup {

    // 태그 하나: 글자와 비중(많이 언급될수록 큼). 순서는 비중으로 정한다
    public static class Tag {
        public final String text;
        public final int weight;

        public Tag(@NonNull String text, int weight) {
            this.text = text;
            this.weight = weight;
        }
    }

    private static final float MAX_SP = 28f;   // 1등
    private static final float MIN_SP = 13f;   // 꼴등
    private static final int BOLD_RANKS = 3;

    private final int gapX = dp(14);
    private final int gapY = dp(8);
    private final int jitter = dp(5);
    private final List<int[]> offsets = new ArrayList<>();         // 태그(순위)마다 [dx, dy]
    private final List<List<Integer>> rows = new ArrayList<>();    // 위에서부터 줄마다 태그 순위들 (왼쪽부터)

    public TagCloudView(Context context) {
        super(context);
    }

    public TagCloudView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void setTags(@NonNull List<Tag> tags) {
        removeAllViews();
        offsets.clear();
        List<Tag> ranked = new ArrayList<>(tags);
        ranked.sort((a, b) -> b.weight - a.weight);   // 많이 언급된 순 (같으면 받은 순서)
        Random random = new Random(tags.toString().hashCode() + tags.size());
        int color = ContextCompat.getColor(getContext(), R.color.brand_orange);
        int n = ranked.size();
        for (int rank = 0; rank < n; rank++) {
            float t = n <= 1 ? 0f : rank / (float) (n - 1);   // 1등 0 → 꼴등 1
            TextView text = new TextView(getContext());
            text.setText(ranked.get(rank).text);
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, MAX_SP - (MAX_SP - MIN_SP) * t);
            text.setTypeface(Typeface.DEFAULT, rank < BOLD_RANKS ? Typeface.BOLD : Typeface.NORMAL);
            text.setTextColor(color);
            text.setAlpha(1f - 0.4f * t);
            text.setIncludeFontPadding(false);
            text.setMaxLines(1);
            addView(text);   // 자식 순서 = 순위
            offsets.add(rank == 0 ? new int[]{0, 0}   // 1등은 정가운데 그대로
                : new int[]{random.nextInt(jitter * 2 + 1) - jitter, random.nextInt(jitter * 2 + 1) - jitter});
        }
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int available = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        int childSpec = MeasureSpec.makeMeasureSpec(available, MeasureSpec.AT_MOST);
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).measure(childSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }
        buildRows(available);

        int height = getPaddingTop() + getPaddingBottom() + jitter * 2;
        for (int r = 0; r < rows.size(); r++) {
            height += rowHeight(rows.get(r)) + (r > 0 ? gapY : 0);
        }
        setMeasuredDimension(width, getChildCount() == 0 ? 0 : resolveSize(height, heightMeasureSpec));
    }

    // 1등부터 차례로: 지금 줄의 오른쪽·왼쪽에 번갈아 붙이고, 넘치면 새 줄을 가운데 줄의 위·아래에 번갈아 만든다
    private void buildRows(int available) {
        rows.clear();
        Deque<List<Integer>> stack = new ArrayDeque<>();   // 위에서부터 순서
        Deque<Integer> current = new ArrayDeque<>();
        int currentWidth = 0;
        boolean addRight = true;
        boolean nextRowAbove = true;
        List<Integer> currentRow = null;
        for (int rank = 0; rank < getChildCount(); rank++) {
            int w = getChildAt(rank).getMeasuredWidth();
            int needed = current.isEmpty() ? w : currentWidth + gapX + w;
            if (!current.isEmpty() && needed > available) {
                // 지금 줄 마감 → 새 줄을 가운데 기준 위·아래에 번갈아
                current = new ArrayDeque<>();
                currentWidth = 0;
                addRight = true;
                currentRow = new ArrayList<>();
                if (nextRowAbove) stack.addFirst(currentRow); else stack.addLast(currentRow);
                nextRowAbove = !nextRowAbove;
                needed = w;
            }
            if (currentRow == null) {
                currentRow = new ArrayList<>();
                stack.addLast(currentRow);
            }
            if (addRight) current.addLast(rank); else current.addFirst(rank);
            addRight = !addRight;
            currentWidth = needed;
            currentRow.clear();
            currentRow.addAll(current);
        }
        rows.addAll(stack);
    }

    private int rowHeight(List<Integer> row) {
        int h = 0;
        for (int i : row) h = Math.max(h, getChildAt(i).getMeasuredHeight());
        return h;
    }

    private int rowWidth(List<Integer> row) {
        int w = 0;
        for (int i : row) w += getChildAt(i).getMeasuredWidth();
        return w + Math.max(0, row.size() - 1) * gapX;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int y = getPaddingTop() + jitter;
        for (List<Integer> row : rows) {
            int rh = rowHeight(row);
            int x = getPaddingLeft() + (width - getPaddingLeft() - getPaddingRight() - rowWidth(row)) / 2;
            for (int i : row) {
                View child = getChildAt(i);
                int[] offset = offsets.get(i);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int cy = y + (rh - ch) / 2 + offset[1];
                int cx = x + offset[0] / 2;   // 좌우는 반만 흔들어 옆 태그와 겹치지 않게
                child.layout(cx, cy, cx + cw, cy + ch);
                x += cw + gapX;
            }
            y += rh + gapY;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
