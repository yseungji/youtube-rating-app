package com.example.viewit.data.youtube;

import androidx.annotation.Nullable;

// 영상 상세 채널 줄에 보여 줄 채널 사진·구독자 수 (channels.list, 1유닛). 앱이 켜져 있는 동안 메모리에 둔다
public final class ChannelInfo {

    public static final long HIDDEN = -1;   // 채널이 구독자 수를 숨김

    @Nullable
    public final String thumbnailUrl;
    public final long subscriberCount;

    ChannelInfo(@Nullable String thumbnailUrl, long subscriberCount) {
        this.thumbnailUrl = thumbnailUrl;
        this.subscriberCount = subscriberCount;
    }
}
