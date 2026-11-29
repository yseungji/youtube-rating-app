package com.example.viewit.notification;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.TaskStackBuilder;
import androidx.core.content.ContextCompat;

import com.example.viewit.MainActivity;
import com.example.viewit.R;
import com.example.viewit.ui.videodetail.VideoDetailActivity;

import java.util.Map;

// 내 평가에 좋아요·댓글이 달렸다는 알림을 폰에 띄운다.
// 서버 함수가 보낸 data(type, ratingId, videoId, categoryId, title, body)를 그대로 쓴다.
// 누르면 그 영상 상세로 가고, 뒤로 가면 앱 메인(피드)으로 돌아온다.
public final class ReactionNotifier {

    public static final String CHANNEL_ID = "reactions";

    private ReactionNotifier() {
    }

    // 알림 채널(설정 → 알림에서 켜고 끄는 단위). 여러 번 불러도 한 번만 만들어진다
    public static void ensureChannel(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID,
                context.getString(R.string.notification_channel_reactions),
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription(context.getString(R.string.notification_channel_reactions_desc));
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    public static void show(@NonNull Context context, @NonNull Map<String, String> data) {
        String title = data.get("title");
        String body = data.get("body");
        String videoId = data.get("videoId");
        if (TextUtils.isEmpty(title) || TextUtils.isEmpty(videoId)) {
            return;
        }
        // Android 13부터는 알림 권한을 허용해야 보인다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        ensureChannel(context);

        Intent detail = new Intent(context, VideoDetailActivity.class);
        detail.putExtra(VideoDetailActivity.EXTRA_VIDEO_ID, videoId);
        detail.putExtra(VideoDetailActivity.EXTRA_CATEGORY_ID, data.get("categoryId"));
        PendingIntent pendingIntent = TaskStackBuilder.create(context)
                .addNextIntent(new Intent(context, MainActivity.class))
                .addNextIntent(detail)
                .getPendingIntent(notificationId(data),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(ContextCompat.getColor(context, R.color.brand_orange))
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        NotificationManagerCompat.from(context).notify(notificationId(data), builder.build());
    }

    // 같은 평가의 같은 종류(좋아요/댓글) 알림은 한 칸에 덮어쓴다 (좋아요가 여러 개 와도 알림이 쌓이지 않게)
    private static int notificationId(Map<String, String> data) {
        return (data.get("ratingId") + ":" + data.get("type")).hashCode();
    }
}
