package com.example.viewit.data.model;

// 구독 채널 하나 (8.2). users/{uid}/subscriptions/{channelId} 문서.
// 주인 앱이 YouTube에서 받아 올려 두고, 다른 사람은 공개 범위(subscriptionVisibility)가 허용하면 읽는다.
public class SubscribedChannel {

    private String channelId;     // 문서 ID(YouTube 채널 ID). 필드로는 저장하지 않음
    private String title;         // 채널 이름
    private String thumbnailUrl;  // 채널 사진
    private long order;           // YouTube가 준 순서 (관련성 순)

    public SubscribedChannel() {
    }

    public SubscribedChannel(String channelId, String title, String thumbnailUrl, long order) {
        this.channelId = channelId;
        this.title = title;
        this.thumbnailUrl = thumbnailUrl;
        this.order = order;
    }

    @com.google.firebase.firestore.Exclude
    public String getChannelId() {
        return channelId;
    }

    public void setChannelId(String channelId) {
        this.channelId = channelId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getThumbnailUrl() {
        return thumbnailUrl;
    }

    public void setThumbnailUrl(String thumbnailUrl) {
        this.thumbnailUrl = thumbnailUrl;
    }

    public long getOrder() {
        return order;
    }

    public void setOrder(long order) {
        this.order = order;
    }
}
