package com.example.viewit.ui.common;

import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.example.viewit.R;
import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.User;
import com.example.viewit.databinding.ViewAuthorBinding;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

// 작성자 칸(view_author)에 프로필 사진과 지금 프로필(이름·아이디)을 보여 준다 (장주원).
// 피드·영상 상세 평가·댓글·댓글 창 원본 평가가 모두 view_author를 쓰므로, 프로필을 바꾸면 여기서 다 같이 바뀐다.
//
// 사용 예 (어댑터의 bind):
//   AuthorViews.showPhoto(itemBinding.feedAuthor, user.getPhotoUrl());       // 이미 User를 받아 온 곳
//   AuthorViews.refresh(binding.commentAuthor, comment.getUserId(), timeText, null);  // 저장된 이름만 있는 곳(댓글)
public final class AuthorViews {

    // 같은 사람의 댓글이 여러 개여도 한 번만 읽도록 잠깐 기억한다. 내 프로필을 바꾸면 바로 지운다
    private static final long CACHE_MILLIS = 60_000L;
    private static final Map<String, Task<DocumentSnapshot>> profiles = new HashMap<>();
    private static final Map<String, Long> loadedAt = new HashMap<>();
    // 내 프로필을 바꿀 때마다 1씩 올라간다. 피드처럼 화면이 살아 있는 곳은 이 값이 바뀌었으면 목록을 다시 그린다
    private static int profileVersion;

    public interface OnProfileLoaded {
        void onProfileLoaded(@NonNull User user);
    }

    private AuthorViews() {
    }

    // 사진이 있으면 동그란 사진, 없으면 이니셜 원을 보여 준다. 목록 줄이 재사용되므로 매번 부른다
    public static void showPhoto(@NonNull ViewAuthorBinding author, @Nullable String photoUrl) {
        if (TextUtils.isEmpty(photoUrl)) {
            Glide.with(author.authorPhoto).clear(author.authorPhoto);
            author.authorPhoto.setVisibility(View.GONE);
            author.authorAvatar.setVisibility(View.VISIBLE);
            return;
        }
        author.authorPhoto.setVisibility(View.VISIBLE);
        author.authorAvatar.setVisibility(View.INVISIBLE);   // 자리는 그대로 (사진이 늦게 와도 줄이 안 흔들리게)
        Glide.with(author.authorPhoto)
                .load(photoUrl)
                .placeholder(R.drawable.avatar_default)
                .error(R.drawable.avatar_default)
                .circleCrop()
                .into(author.authorPhoto);
    }

    // 작성자의 지금 프로필을 읽어 이름·이니셜·"@아이디 · 시각"·사진을 바꾼다.
    // 그 사이 줄이 다른 사람으로 재사용됐으면 무시한다. listener는 화면 쪽 데이터도 고치고 싶을 때만 (없으면 null)
    public static void refresh(@NonNull ViewAuthorBinding author, @Nullable String uid,
                               @NonNull String timeText, @Nullable OnProfileLoaded listener) {
        View root = author.getRoot();
        root.setTag(R.id.author_photo, uid);
        showPhoto(author, null);   // 불러오기 전까지는 이니셜 (재사용된 줄에 다른 사람 사진이 남지 않게)
        if (TextUtils.isEmpty(uid) || uid.contains("/")) {
            return;
        }
        loadProfile(uid).addOnSuccessListener(snapshot -> {
            if (!uid.equals(root.getTag(R.id.author_photo)) || !snapshot.exists()) {
                return;
            }
            User user;
            try {
                user = snapshot.toObject(User.class);
            } catch (RuntimeException ignored) {
                return;
            }
            if (user == null) {
                return;
            }
            String name = user.getDisplayName();
            if (!TextUtils.isEmpty(name) && !name.trim().isEmpty()) {
                name = name.trim();
                author.authorName.setText(name);
                author.authorAvatar.setText(name.substring(0, name.offsetByCodePoints(0, 1)));
            }
            String username = user.getUsername();
            author.authorMeta.setText(TextUtils.isEmpty(username) ? timeText
                    : root.getContext().getString(R.string.author_meta, username, timeText));
            showPhoto(author, user.getPhotoUrl());
            if (listener != null) {
                listener.onProfileLoaded(user);
            }
        });
    }

    // 화면에 직접 그리지 않고 프로필만 받고 싶을 때 (댓글 창 원본 평가 카드의 사진 등). 없거나 실패하면 부르지 않는다
    public static void load(@Nullable String uid, @NonNull OnProfileLoaded listener) {
        if (TextUtils.isEmpty(uid) || uid.contains("/")) {
            return;
        }
        loadProfile(uid).addOnSuccessListener(snapshot -> {
            if (!snapshot.exists()) {
                return;
            }
            try {
                User user = snapshot.toObject(User.class);
                if (user != null) {
                    listener.onProfileLoaded(user);
                }
            } catch (RuntimeException ignored) {
            }
        });
    }

    private static Task<DocumentSnapshot> loadProfile(@NonNull String uid) {
        Task<DocumentSnapshot> task = profiles.get(uid);
        Long at = loadedAt.get(uid);
        long now = SystemClock.elapsedRealtime();
        boolean stale = at == null || now - at > CACHE_MILLIS
                || (task != null && task.isComplete() && !task.isSuccessful());
        if (task == null || stale) {
            task = FirebaseFirestore.getInstance().collection(FirestorePaths.USERS).document(uid).get();
            profiles.put(uid, task);
            loadedAt.put(uid, now);
        }
        return task;
    }

    // 프로필을 저장한 뒤 부른다: 기억해 둔 내 프로필을 지우고, 살아 있는 목록이 다시 그리도록 알린다
    public static void onProfileChanged(@NonNull String uid) {
        profiles.remove(uid);
        loadedAt.remove(uid);
        profileVersion++;
    }

    public static int profileVersion() {
        return profileVersion;
    }
}
