package com.example.viewit.notification;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;

// 푸시를 받는 곳. 서버 함수는 data만 담아 보내므로(알림 모양은 앱이 정함),
// 앱이 켜져 있든 꺼져 있든 onMessageReceived가 불리고 여기서 알림을 띄운다.
public class ViewitMessagingService extends FirebaseMessagingService {

    @Override
    public void onNewToken(@NonNull String token) {
        PushTokenRepository.saveToken(token);
    }

    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        if (!message.getData().isEmpty()) {
            ReactionNotifier.show(this, message.getData());
        }
    }
}
