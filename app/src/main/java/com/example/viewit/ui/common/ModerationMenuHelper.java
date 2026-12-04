package com.example.viewit.ui.common;

import android.text.TextUtils;

import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

// 피드·영상 상세·댓글의 우측 상단 ⋮(더보기) 버튼 표시 여부를 공통으로 판별한다 (5.5, 6.3).
public final class ModerationMenuHelper {

    private ModerationMenuHelper() {
    }

    // 로그인 중이고 다른 사람이 작성한 콘텐츠일 때만 ⋮ 버튼을 보여 준다.
    public static boolean canModerate(@Nullable String authorUid) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user != null
                && !TextUtils.isEmpty(authorUid)
                && !user.getUid().equals(authorUid.trim());
    }
}
