package com.example.viewit.data.model;

// Firestore 컬렉션 이름. 문자열을 직접 쓰지 말고 이 상수를 사용한다. (docs/FIRESTORE_SCHEMA.md)
public final class FirestorePaths {

    public static final String USERS = "users";
    public static final String USERNAMES = "usernames";
    public static final String CATEGORIES = "categories";
    public static final String VIDEOS = "videos";
    public static final String RATINGS = "ratings";
    public static final String FOLLOWS = "follows";
    public static final String REPORTS = "reports";                 // 리뷰·댓글 신고 (5.5)

    // users/{uid} 아래 하위 컬렉션
    public static final String SETTINGS = "settings";
    public static final String INTEGRATIONS = "integrations";
    public static final String WATCH_HISTORY = "watchHistory";
    public static final String WATCH_LATER = "watchLater";
    public static final String BLOCKED_USERS = "blockedUsers";
    public static final String RATING_READ_STATES = "ratingReadStates";
    public static final String FCM_TOKENS = "fcmTokens";   // 푸시 알림 토큰 (문서 ID = 토큰)
    public static final String HIDDEN_VIDEOS = "hiddenVideos";       // 관심 없음: 동영상 (문서 ID = 영상 ID)
    public static final String HIDDEN_CHANNELS = "hiddenChannels";   // 관심 없음: 채널 (문서 ID = 채널 ID)
    public static final String HIDDEN_RATINGS = "hiddenRatings";     // 숨긴 리뷰 (문서 ID = 평가 ID, 5.5)
    public static final String HIDDEN_COMMENTS = "hiddenComments";   // 숨긴 댓글 (문서 ID = 평가ID_댓글ID, 5.5)
    public static final String SUBSCRIPTIONS = "subscriptions";   // 구독 채널 (문서 ID = 채널 ID, 8.2)

    // ratings/{ratingId} 아래 하위 컬렉션
    public static final String LIKES = "likes";
    public static final String COMMENTS = "comments";

    private FirestorePaths() {
    }
}
