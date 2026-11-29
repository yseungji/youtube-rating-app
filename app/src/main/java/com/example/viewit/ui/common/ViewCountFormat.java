package com.example.viewit.ui.common;

import android.content.Context;

import androidx.annotation.NonNull;

import com.example.viewit.R;

import java.text.DecimalFormat;

// 조회수를 YouTube 한국어처럼 줄여 쓴다: 3,456 / 1.2만 / 12만 / 1.2억 / 12억
public final class ViewCountFormat {

    private static final long MAN = 10_000L;             // 만
    private static final long EOK = 100_000_000L;        // 억

    private ViewCountFormat() {
    }

    @NonNull
    public static String format(@NonNull Context context, long count) {
        if (count < MAN) {
            return new DecimalFormat("#,###").format(count);
        }
        if (count < EOK) {
            return context.getString(R.string.count_man, shorten(count, MAN));
        }
        return context.getString(R.string.count_eok, shorten(count, EOK));
    }

    // 10 미만이면 소수 첫째 자리까지(1.2), 그 이상이면 정수(12). 반올림하지 않고 버린다 (YouTube와 같게)
    private static String shorten(long count, long unit) {
        long whole = count / unit;
        if (whole >= 10) {
            return new DecimalFormat("#,###").format(whole);
        }
        long tenth = (count % unit) * 10 / unit;
        return tenth == 0 ? String.valueOf(whole) : whole + "." + tenth;
    }
}
