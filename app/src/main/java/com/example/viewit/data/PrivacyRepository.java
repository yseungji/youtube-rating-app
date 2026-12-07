package com.example.viewit.data;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.data.model.FirestorePaths;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

// 구독 채널 공개 범위 (6.3·8.2). users/{uid}/settings/privacy 문서 하나.
// 값은 public(전체 공개) / followers(팔로워만) / private(나만 보기). 문서나 값이 없으면 나만 보기로 본다 (2026-12-07 전체 공개에서 바꿈).
// 실제로 막는 것은 firestore.rules(subscriptions 읽기)다.
// 2026-11-29: 보관함·최근 본 영상은 본인만 보도록 바뀌어 공개 범위에서 뺐다 (예전 문서에 남은 값은 쓰지 않음).
public class PrivacyRepository {

    private static final String TAG = "PrivacyRepository";
    private static final String DOC_PRIVACY = "privacy";

    public static final String PUBLIC = "public";
    public static final String FOLLOWERS = "followers";
    public static final String PRIVATE = "private";
    public static final String DEFAULT = PRIVATE;

    public static final String FIELD_SUBSCRIPTIONS = "subscriptionVisibility";

    public interface Callback<T> {
        void onSuccess(T result);

        void onError(@NonNull Exception error);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    // uid의 구독 채널 공개 범위 (없으면 나만 보기)
    public void loadSubscriptionVisibility(@NonNull String uid, @NonNull Callback<String> callback) {
        privacyRef(uid).get()
            .addOnSuccessListener(doc -> callback.onSuccess(valueOf(doc, FIELD_SUBSCRIPTIONS)))
            .addOnFailureListener(e -> {
                Log.w(TAG, "privacy load failed", e);
                callback.onError(e);
            });
    }

    // 내 공개 범위 하나 바꾸기
    public void save(@NonNull String myUid, @NonNull String field, @NonNull String value,
                     @NonNull Callback<Void> callback) {
        Map<String, Object> data = new HashMap<>();
        data.put(field, value);
        data.put("updatedAt", FieldValue.serverTimestamp());
        privacyRef(myUid).set(data, SetOptions.merge())
            .addOnSuccessListener(unused -> callback.onSuccess(null))
            .addOnFailureListener(e -> {
                Log.w(TAG, "privacy save failed", e);
                callback.onError(e);
            });
    }

    private static String valueOf(@Nullable DocumentSnapshot doc, String field) {
        String value = doc == null || !doc.exists() ? null : doc.getString(field);
        if (PUBLIC.equals(value) || FOLLOWERS.equals(value) || PRIVATE.equals(value)) {
            return value;
        }
        return DEFAULT;
    }

    private DocumentReference privacyRef(String uid) {
        return db.collection(FirestorePaths.USERS).document(uid)
            .collection(FirestorePaths.SETTINGS).document(DOC_PRIVACY);
    }
}
