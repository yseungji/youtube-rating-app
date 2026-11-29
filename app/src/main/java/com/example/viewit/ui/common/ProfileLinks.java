package com.example.viewit.ui.common;

import android.content.Context;
import android.content.Intent;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.ui.profile.UserProfileActivity;

// 작성자(아바타·이름·아이디)를 누르면 그 사람 프로필로 간다 (장주원).
// 피드 카드·영상 상세 평가·댓글·댓글 창의 원본 평가 등 view_author를 쓰는 곳은 모두 이걸 부른다.
// 내 이름을 눌러도 같은 화면이 열리고, ProfileFragment가 내 프로필(편집 버튼 등)로 그린다.
//
// 사용 예 (어댑터의 bind):
//   ProfileLinks.bind(itemBinding.feedAuthor.authorLink, rating.getUserId());  // 아바타·이름 부분만
public final class ProfileLinks {

    private ProfileLinks() {
    }

    public static void open(@NonNull Context context, @NonNull String uid) {
        Intent intent = new Intent(context, UserProfileActivity.class);
        intent.putExtra(UserProfileActivity.EXTRA_UID, uid);
        context.startActivity(intent);
    }

    // 목록 줄은 재사용되므로 매번 불러서 이전 사람의 클릭을 덮어쓴다. uid가 없으면 눌러도 아무 일 없게 한다
    public static void bind(@NonNull View authorView, @Nullable String uid) {
        if (TextUtils.isEmpty(uid) || uid.contains("/")) {
            authorView.setOnClickListener(null);
            authorView.setClickable(false);
            return;
        }
        authorView.setOnClickListener(v -> open(v.getContext(), uid));
    }
}
