package com.example.viewit.data.model;

import androidx.annotation.Nullable;

import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.ServerTimestamp;

import java.util.Map;

// ratings/{uid}_{videoId} 문서. 사용자 한 명이 영상 하나에 평가 하나만 쓰고, 이후에는 같은 문서를 수정한다.
public class Rating {

    public static final double MIN_SCORE = 0.5;
    public static final int MAX_SCORE = 5;
    public static final int MIN_BUCKET = 1;
    public static final String CRITERION_1 = "c1";
    public static final String CRITERION_2 = "c2";
    public static final String CRITERION_3 = "c3";
    public static final String[] CRITERIA_KEYS = { CRITERION_1, CRITERION_2, CRITERION_3 };
    public static final String VISIBILITY_PUBLIC = "public";
    public static final String VISIBILITY_PRIVATE = "private";
    private static final double EPSILON = 1e-6;

    @DocumentId
    private String id;                  // 문서 ID({uid}_{videoId}). 필드로는 저장하지 않음
    private String userId;              // 작성자 UID
    private String videoId;             // 영상 ID
    private String categoryId;          // 영상의 카테고리 ID (videos.categoryId와 같게 유지)
    private double score;               // 0.5~5.0 (0.1 단위, 세부 기준 3개 평균). 0점은 저장하지 않는다
    @Nullable
    private Map<String, Double> criteria; // 선택. 카테고리별 세부 기준 3개 (c1~c3, 각 0.5~5.0, 0.5 단위)
    private String comment = "";        // 선택 한줄평, 미입력 시 빈 문자열
    private String visibility = VISIBILITY_PUBLIC; // public 또는 private
    private long likeCount;             // 좋아요 수, 새 평가는 0
    private long commentCount;          // 댓글 수, 새 평가는 0
    @com.google.firebase.firestore.Exclude
    private boolean likedByCurrentUser; // 현재 로그인한 사용자가 좋아요를 눌렀는지 여부 (Firestore 저장 제외)
    @ServerTimestamp
    private Timestamp createdAt;        // 최초 작성 시각 (새 평가 판단 기준)
    @ServerTimestamp
    private Timestamp updatedAt;        // 마지막 수정 시각

    public Rating() {
    }

    // 평가 문서 ID. Firebase UID에는 밑줄이 없어서, YouTube 영상 ID에 밑줄이 있어도 첫 밑줄로 구분된다.
    public static String documentId(String uid, String videoId) {
        return uid + "_" + videoId;
    }

    // 최종 점수: 0.5~5.0, 0.1 단위 (예: 4.2, 4.0, 0.5)
    public static boolean isValidScore(double score) {
        if (Double.isNaN(score) || Double.isInfinite(score)) {
            return false;
        }
        double scaled = score * 10.0;
        return Math.abs(scaled - Math.round(scaled)) < EPSILON
                && score >= MIN_SCORE - EPSILON
                && score <= MAX_SCORE + EPSILON;
    }

    // 세부 기준 점수: 0.5~5.0, 0.5 단위 (예: 0.5, 1.0, ..., 5.0)
    public static boolean isValidCriterionScore(double score) {
        if (Double.isNaN(score) || Double.isInfinite(score)) {
            return false;
        }
        double doubled = score * 2.0;
        return Math.abs(doubled - Math.round(doubled)) < EPSILON
                && score >= MIN_SCORE - EPSILON
                && score <= MAX_SCORE + EPSILON;
    }

    // 세부 기준 3개 맵(c1, c2, c3)이 모두 유효한 0.5 단위 점수인지 확인한다.
    public static boolean isValidCriteria(@Nullable Map<String, Double> criteria) {
        if (criteria == null || criteria.size() != CRITERIA_KEYS.length) {
            return false;
        }
        for (String key : CRITERIA_KEYS) {
            Double value = criteria.get(key);
            if (value == null || !isValidCriterionScore(value)) {
                return false;
            }
        }
        return true;
    }

    public static double roundToTenth(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    public static double roundToHalf(double value) {
        double rounded = Math.round(value * 2.0) / 2.0;
        return Math.max(MIN_SCORE, Math.min(MAX_SCORE, rounded));
    }

    // 세부 기준 3개의 평균을 0.1 단위로 반올림한다. 하나라도 유효하지 않으면 0.0
    public static double averageCriteria(double c1, double c2, double c3) {
        if (!isValidCriterionScore(c1) || !isValidCriterionScore(c2) || !isValidCriterionScore(c3)) {
            return 0.0;
        }
        return roundToTenth((c1 + c2 + c3) / 3.0);
    }

    // 분포 막대 구간(1~5): 0.5~1.9 → 1, 2.0~2.9 → 2, 3.0~3.9 → 3, 4.0~4.9 → 4, 5.0 → 5
    public static int distributionBucket(double score) {
        if (score >= 5.0 - EPSILON) {
            return 5;
        }
        if (score >= 4.0 - EPSILON) {
            return 4;
        }
        if (score >= 3.0 - EPSILON) {
            return 3;
        }
        if (score >= 2.0 - EPSILON) {
            return 2;
        }
        return 1;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getVideoId() {
        return videoId;
    }

    public void setVideoId(String videoId) {
        this.videoId = videoId;
    }

    public String getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(String categoryId) {
        this.categoryId = categoryId;
    }

    public double getScore() {
        return score;
    }

    public void setScore(double score) {
        this.score = score;
    }

    @Nullable
    public Map<String, Double> getCriteria() {
        return criteria;
    }

    public void setCriteria(@Nullable Map<String, Double> criteria) {
        this.criteria = criteria;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public String getVisibility() {
        return visibility;
    }

    public void setVisibility(String visibility) {
        this.visibility = visibility;
    }

    public long getLikeCount() {
        return likeCount;
    }

    public void setLikeCount(long likeCount) {
        this.likeCount = likeCount;
    }

    public boolean isLikedByCurrentUser() {
        return likedByCurrentUser;
    }

    public void setLikedByCurrentUser(boolean likedByCurrentUser) {
        this.likedByCurrentUser = likedByCurrentUser;
    }

    public long getCommentCount() {
        return commentCount;
    }

    public void setCommentCount(long commentCount) {
        this.commentCount = commentCount;
    }

    public Timestamp getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt;
    }

    public Timestamp getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Timestamp updatedAt) {
        this.updatedAt = updatedAt;
    }
}
