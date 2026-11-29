package com.example.viewit.notification;

import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.data.model.FirestorePaths;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.HashMap;
import java.util.Map;

// 푸시 알림 토큰 (내 평가에 좋아요·댓글 알림).
// 이 기기의 FCM 토큰을 users/{uid}/fcmTokens/{토큰} 에 저장해 두면,
// 서버 함수(functions/index.js)가 내 평가에 좋아요·댓글이 생길 때 이 토큰들로 알림을 보낸다.
// 문서 ID가 토큰이라 같은 기기에서 여러 번 저장해도 하나만 남는다.
public final class PushTokenRepository {

    private static final String TAG = "PushToken";

    private PushTokenRepository() {
    }

    // 앱을 켤 때(로그인 상태) 지금 토큰을 저장한다
    public static void registerCurrentToken() {
        FirebaseMessaging.getInstance().getToken()
                .addOnSuccessListener(PushTokenRepository::saveToken)
                .addOnFailureListener(e -> Log.w(TAG, "token load failed", e));
    }

    // 토큰이 새로 바뀌었을 때(ViewitMessagingService.onNewToken)도 부른다. 로그인 안 했으면 저장하지 않는다
    public static void saveToken(@Nullable String token) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || TextUtils.isEmpty(token)) {
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("platform", "android");
        data.put("updatedAt", FieldValue.serverTimestamp());
        FirebaseFirestore.getInstance()
                .collection(FirestorePaths.USERS).document(user.getUid())
                .collection(FirestorePaths.FCM_TOKENS).document(token)
                .set(data, SetOptions.merge())
                .addOnFailureListener(e -> Log.w(TAG, "token save failed", e));
    }

    // 로그아웃 전: 이 기기 토큰 문서를 지우고 토큰 자체도 폐기한다 (다른 계정으로 로그인해도 예전 계정 알림이 안 오게).
    // 문서 삭제는 기다리지 않는다. 지우지 못해도 폐기된 토큰은 서버 함수가 보내다 실패하면 스스로 지운다.
    public static void unregister(@NonNull Runnable onDone) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            String token = task.isSuccessful() ? task.getResult() : null;
            if (user != null && !TextUtils.isEmpty(token)) {
                FirebaseFirestore.getInstance()
                        .collection(FirestorePaths.USERS).document(user.getUid())
                        .collection(FirestorePaths.FCM_TOKENS).document(token)
                        .delete();
            }
            FirebaseMessaging.getInstance().deleteToken();
            onDone.run();
        });
    }
}
