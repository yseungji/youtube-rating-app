package com.example.viewit.ui.common;

import android.content.Context;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.R;
import com.example.viewit.ui.onboarding.TopicCatalog;

// YouTube 카테고리 ID → 이름 (관심 주제 화면과 같은 이름). 모르는 ID는 "기타"
public final class CategoryNames {

    private CategoryNames() {
    }

    @NonNull
    public static String of(@NonNull Context context, @Nullable String categoryId) {
        if (!TextUtils.isEmpty(categoryId)) {
            for (int i = 0; i < TopicCatalog.IDS.length; i++) {
                if (TopicCatalog.IDS[i].equals(categoryId.trim())) {
                    return context.getString(TopicCatalog.NAMES[i]);
                }
            }
        }
        return context.getString(R.string.taste_category_other);
    }
}
