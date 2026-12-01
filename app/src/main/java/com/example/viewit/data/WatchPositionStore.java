package com.example.viewit.data;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

// 영상을 어디까지 봤는지 (이어보기). 이 기기에만 SharedPreferences로 저장한다 (서버 저장 없음).
// 키: 영상 ID, 값: 본 위치(초). 거의 끝까지 봤거나 끝까지 보면 지워서 다음엔 처음부터 재생한다.
public final class WatchPositionStore {

    private static final String PREFS = "watch_positions";
    private static final float MIN_SECONDS = 5f;        // 이보다 앞이면 저장하지 않음 (처음부터 봐도 되는 정도)
    private static final float NEAR_END_RATIO = 0.95f;  // 95% 넘게 봤으면 다 본 것으로

    private WatchPositionStore() {
    }

    // 이어볼 위치(초). 없으면 0
    public static float get(@NonNull Context context, @NonNull String videoId) {
        return prefs(context).getFloat(videoId, 0f);
    }

    // 본 위치 저장. durationSeconds를 모르면(0) 끝 근처 판단 없이 저장
    public static void save(@NonNull Context context, @NonNull String videoId, float seconds, float durationSeconds) {
        boolean nearEnd = durationSeconds > 0 && seconds >= durationSeconds * NEAR_END_RATIO;
        if (seconds < MIN_SECONDS || nearEnd) {
            clear(context, videoId);
            return;
        }
        prefs(context).edit().putFloat(videoId, seconds).apply();
    }

    public static void clear(@NonNull Context context, @NonNull String videoId) {
        prefs(context).edit().remove(videoId).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
