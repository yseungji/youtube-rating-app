package com.example.viewit.data.model;

// 피드 중간 "나와 취향이 비슷한 사람" 카드의 한 사람. Firestore에 저장하지 않고 화면에서만 쓴다.
// 일치도는 프로필 성향 탭과 같은 식이다: 100 - (같이 평가한 영상의 평균 별점 차이 ÷ 4.5 × 100)
public class SimilarUser {

    private final String uid;
    private final String displayName;
    private final String username;
    private final String photoUrl;
    private final int matchPercent;    // 0~100
    private final int commonCount;     // 나와 같이 평가한 영상 수
    private boolean followedByMe;      // 카드에서 팔로우를 누르면 true (버튼 모양)

    public SimilarUser(String uid, String displayName, String username, String photoUrl,
                       int matchPercent, int commonCount) {
        this.uid = uid;
        this.displayName = displayName;
        this.username = username;
        this.photoUrl = photoUrl;
        this.matchPercent = matchPercent;
        this.commonCount = commonCount;
    }

    public String getUid() {
        return uid;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getUsername() {
        return username;
    }

    public String getPhotoUrl() {
        return photoUrl;
    }

    public int getMatchPercent() {
        return matchPercent;
    }

    public int getCommonCount() {
        return commonCount;
    }

    public boolean isFollowedByMe() {
        return followedByMe;
    }

    public void setFollowedByMe(boolean followedByMe) {
        this.followedByMe = followedByMe;
    }
}
