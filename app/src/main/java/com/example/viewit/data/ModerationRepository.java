package com.example.viewit.data;

import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.data.model.FirestorePaths;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

// 리뷰·댓글 신고·숨김(5.5) 및 차단 사용자 필터(6.3 연계)를 공통으로 관리하는 저장소.
// - 숨김: users/{uid}/hiddenRatings/{ratingId}, users/{uid}/hiddenComments/{ratingId}_{commentId}
// - 신고: reports/{reporterUid}_{targetType}_{targetKey}
// - 차단 목록: BlockRepository.blockedIdsTask(uid)와 함께 한 번에 불러 화면 필터에 사용한다.
public class ModerationRepository {

    private static final String TAG = "ModerationRepository";

    public static final String TARGET_RATING = "rating";
    public static final String TARGET_COMMENT = "comment";

    public static final String REASON_SPAM = "spam";
    public static final String REASON_ABUSIVE = "abusive";
    public static final String REASON_SPOILER = "spoiler";
    public static final String REASON_INAPPROPRIATE = "inappropriate";
    public static final String REASON_OTHER = "other";

    public static final int MAX_DETAIL_LENGTH = 300;

    private static final Set<String> VALID_REASONS = Collections.unmodifiableSet(new HashSet<>(
            Arrays.asList(REASON_SPAM, REASON_ABUSIVE, REASON_SPOILER, REASON_INAPPROPRIATE, REASON_OTHER)));

    public enum ReportOutcome {
        SUBMITTED,
        ALREADY_REPORTED
    }

    // 피드·영상 상세·댓글 화면에서 바로 비교할 수 있는 차단/숨김 ID 스냅샷.
    public static final class FilterSnapshot {
        @NonNull
        public final Set<String> blockedUserIds;
        @NonNull
        public final Set<String> hiddenRatingIds;
        @NonNull
        public final Set<String> hiddenCommentKeys;

        public FilterSnapshot(@NonNull Set<String> blockedUserIds,
                              @NonNull Set<String> hiddenRatingIds,
                              @NonNull Set<String> hiddenCommentKeys) {
            this.blockedUserIds = Collections.unmodifiableSet(new HashSet<>(blockedUserIds));
            this.hiddenRatingIds = Collections.unmodifiableSet(new HashSet<>(hiddenRatingIds));
            this.hiddenCommentKeys = Collections.unmodifiableSet(new HashSet<>(hiddenCommentKeys));
        }

        public static FilterSnapshot empty() {
            return new FilterSnapshot(Collections.emptySet(), Collections.emptySet(), Collections.emptySet());
        }

        public boolean isUserBlocked(@Nullable String uid) {
            return !TextUtils.isEmpty(uid) && blockedUserIds.contains(uid);
        }

        public boolean isRatingFiltered(@Nullable String ratingId, @Nullable String authorUid) {
            return isUserBlocked(authorUid)
                    || (!TextUtils.isEmpty(ratingId) && hiddenRatingIds.contains(ratingId));
        }

        public boolean isCommentFiltered(@Nullable String ratingId,
                                         @Nullable String commentId,
                                         @Nullable String authorUid) {
            if (isUserBlocked(authorUid)) {
                return true;
            }
            if (TextUtils.isEmpty(ratingId) || TextUtils.isEmpty(commentId)) {
                return false;
            }
            return hiddenCommentKeys.contains(hiddenCommentKey(ratingId, commentId));
        }
    }

    private static String cacheUid;
    private static boolean hiddenLoaded;
    private static final Set<String> hiddenRatingCache = new HashSet<>();
    private static final Set<String> hiddenCommentCache = new HashSet<>();
    private static final Set<String> lastBlockedCache = new HashSet<>();

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final BlockRepository blockRepository = new BlockRepository();

    @NonNull
    public static String hiddenCommentKey(@NonNull String ratingId, @NonNull String commentId) {
        return ratingId.trim() + "_" + commentId.trim();
    }

    public static boolean isValidReason(@Nullable String reason) {
        return reason != null && VALID_REASONS.contains(reason);
    }

    // ---------- 차단 + 숨김 목록 조회 ----------

    // 차단 사용자 ID는 항상 서버/캐시에서 최신 목록을 읽고, 숨김 목록은 계정당 최초 1회 로드 후 메모리 캐시를 유지한다.
    @NonNull
    public Task<FilterSnapshot> loadFilterSnapshot() {
        final String uid = currentUid();
        if (TextUtils.isEmpty(uid)) {
            return Tasks.forResult(FilterSnapshot.empty());
        }
        Task<Set<String>> blockedTask = blockRepository.blockedIdsTask(uid);
        Task<Void> hiddenTask = ensureHiddenLoaded(uid);
        return Tasks.whenAllComplete(blockedTask, hiddenTask).continueWith(task -> {
            Set<String> blocked;
            synchronized (ModerationRepository.class) {
                resetCacheIfAccountChanged(uid);
                if (blockedTask.isSuccessful() && blockedTask.getResult() != null) {
                    lastBlockedCache.clear();
                    lastBlockedCache.addAll(blockedTask.getResult());
                } else if (blockedTask.getException() != null) {
                    Log.w(TAG, "차단 목록 조회 실패(이전 캐시 사용)", blockedTask.getException());
                }
                blocked = new HashSet<>(lastBlockedCache);
                return new FilterSnapshot(blocked, hiddenRatingCache, hiddenCommentCache);
            }
        });
    }

    private Task<Void> ensureHiddenLoaded(@NonNull final String uid) {
        synchronized (ModerationRepository.class) {
            if (hiddenLoaded && uid.equals(cacheUid)) {
                return Tasks.forResult(null);
            }
        }
        Task<QuerySnapshot> ratingsTask = userCollection(uid, FirestorePaths.HIDDEN_RATINGS).get();
        Task<QuerySnapshot> commentsTask = userCollection(uid, FirestorePaths.HIDDEN_COMMENTS).get();
        return Tasks.whenAllComplete(ratingsTask, commentsTask).continueWith(task -> {
            synchronized (ModerationRepository.class) {
                resetCacheIfAccountChanged(uid);
                if (ratingsTask.isSuccessful() && ratingsTask.getResult() != null) {
                    hiddenRatingCache.clear();
                    for (DocumentSnapshot doc : ratingsTask.getResult().getDocuments()) {
                        hiddenRatingCache.add(doc.getId());
                    }
                } else if (ratingsTask.getException() != null) {
                    Log.w(TAG, "숨긴 리뷰 조회 실패", ratingsTask.getException());
                }
                if (commentsTask.isSuccessful() && commentsTask.getResult() != null) {
                    hiddenCommentCache.clear();
                    for (DocumentSnapshot doc : commentsTask.getResult().getDocuments()) {
                        hiddenCommentCache.add(doc.getId());
                    }
                } else if (commentsTask.getException() != null) {
                    Log.w(TAG, "숨긴 댓글 조회 실패", commentsTask.getException());
                }
                hiddenLoaded = ratingsTask.isSuccessful() && commentsTask.isSuccessful();
            }
            return null;
        });
    }

    // 다른 화면에서 방금 차단했을 때 캐시도 즉시 반영한다.
    public static synchronized void recordBlockedUser(@NonNull String targetUid) {
        String uid = currentUid();
        if (TextUtils.isEmpty(uid) || TextUtils.isEmpty(targetUid)) {
            return;
        }
        resetCacheIfAccountChanged(uid);
        lastBlockedCache.add(targetUid);
    }

    // ---------- 리뷰·댓글 숨김 / 숨김 해제 (5.5) ----------

    @NonNull
    public Task<Void> hideRating(@NonNull String ratingId,
                                 @Nullable String videoId,
                                 @Nullable String authorUid) {
        String uid = currentUid();
        if (TextUtils.isEmpty(uid)) {
            return Tasks.forException(new IllegalStateException("로그인이 필요합니다."));
        }
        String trimmedId = ratingId.trim();
        if (trimmedId.isEmpty() || trimmedId.contains("/")) {
            return Tasks.forException(new IllegalArgumentException("리뷰 ID를 확인하세요."));
        }
        synchronized (ModerationRepository.class) {
            resetCacheIfAccountChanged(uid);
            hiddenRatingCache.add(trimmedId);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("ratingId", trimmedId);
        data.put("videoId", videoId == null ? "" : videoId.trim());
        data.put("authorId", authorUid == null ? "" : authorUid.trim());
        data.put("createdAt", FieldValue.serverTimestamp());
        Log.d(TAG, "리뷰 숨김 저장: ratingId=" + trimmedId);
        return userCollection(uid, FirestorePaths.HIDDEN_RATINGS).document(trimmedId).set(data);
    }

    @NonNull
    public Task<Void> unhideRating(@NonNull String ratingId) {
        String uid = currentUid();
        if (TextUtils.isEmpty(uid)) {
            return Tasks.forException(new IllegalStateException("로그인이 필요합니다."));
        }
        String trimmedId = ratingId.trim();
        if (trimmedId.isEmpty() || trimmedId.contains("/")) {
            return Tasks.forResult(null);
        }
        synchronized (ModerationRepository.class) {
            resetCacheIfAccountChanged(uid);
            hiddenRatingCache.remove(trimmedId);
        }
        Log.d(TAG, "리뷰 숨김 해제: ratingId=" + trimmedId);
        return userCollection(uid, FirestorePaths.HIDDEN_RATINGS).document(trimmedId).delete();
    }

    @NonNull
    public Task<Void> hideComment(@NonNull String ratingId,
                                  @NonNull String commentId,
                                  @Nullable String authorUid) {
        String uid = currentUid();
        if (TextUtils.isEmpty(uid)) {
            return Tasks.forException(new IllegalStateException("로그인이 필요합니다."));
        }
        String trimmedRatingId = ratingId.trim();
        String trimmedCommentId = commentId.trim();
        if (trimmedRatingId.isEmpty() || trimmedRatingId.contains("/")
                || trimmedCommentId.isEmpty() || trimmedCommentId.contains("/")) {
            return Tasks.forException(new IllegalArgumentException("댓글 ID를 확인하세요."));
        }
        String key = hiddenCommentKey(trimmedRatingId, trimmedCommentId);
        synchronized (ModerationRepository.class) {
            resetCacheIfAccountChanged(uid);
            hiddenCommentCache.add(key);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("ratingId", trimmedRatingId);
        data.put("commentId", trimmedCommentId);
        data.put("authorId", authorUid == null ? "" : authorUid.trim());
        data.put("createdAt", FieldValue.serverTimestamp());
        Log.d(TAG, "댓글 숨김 저장: key=" + key);
        return userCollection(uid, FirestorePaths.HIDDEN_COMMENTS).document(key).set(data);
    }

    @NonNull
    public Task<Void> unhideComment(@NonNull String ratingId, @NonNull String commentId) {
        String uid = currentUid();
        if (TextUtils.isEmpty(uid)) {
            return Tasks.forException(new IllegalStateException("로그인이 필요합니다."));
        }
        String trimmedRatingId = ratingId.trim();
        String trimmedCommentId = commentId.trim();
        if (trimmedRatingId.isEmpty() || trimmedRatingId.contains("/")
                || trimmedCommentId.isEmpty() || trimmedCommentId.contains("/")) {
            return Tasks.forResult(null);
        }
        String key = hiddenCommentKey(trimmedRatingId, trimmedCommentId);
        synchronized (ModerationRepository.class) {
            resetCacheIfAccountChanged(uid);
            hiddenCommentCache.remove(key);
        }
        Log.d(TAG, "댓글 숨김 해제: key=" + key);
        return userCollection(uid, FirestorePaths.HIDDEN_COMMENTS).document(key).delete();
    }

    // ---------- 리뷰·댓글 신고 (5.5) ----------

    @NonNull
    public Task<ReportOutcome> reportRating(@NonNull String ratingId,
                                            @Nullable String videoId,
                                            @NonNull String targetAuthorId,
                                            @NonNull String reason,
                                            @Nullable String detail) {
        return submitReport(TARGET_RATING, ratingId, ratingId, videoId, targetAuthorId, reason, detail);
    }

    @NonNull
    public Task<ReportOutcome> reportComment(@NonNull String ratingId,
                                             @NonNull String commentId,
                                             @NonNull String targetAuthorId,
                                             @NonNull String reason,
                                             @Nullable String detail) {
        return submitReport(TARGET_COMMENT, commentId, ratingId, null, targetAuthorId, reason, detail);
    }

    private Task<ReportOutcome> submitReport(@NonNull String targetType,
                                             @NonNull String targetId,
                                             @NonNull String ratingId,
                                             @Nullable String videoId,
                                             @NonNull String targetAuthorId,
                                             @NonNull String reason,
                                             @Nullable String detail) {
        final String uid = currentUid();
        if (TextUtils.isEmpty(uid)) {
            return Tasks.forException(new IllegalStateException("로그인이 필요합니다."));
        }
        String trimmedTargetId = targetId.trim();
        String trimmedRatingId = ratingId.trim();
        String trimmedAuthorId = targetAuthorId.trim();
        if (trimmedTargetId.isEmpty() || trimmedTargetId.contains("/")
                || trimmedRatingId.isEmpty() || trimmedRatingId.contains("/")
                || trimmedAuthorId.isEmpty() || trimmedAuthorId.contains("/")
                || uid.equals(trimmedAuthorId)
                || !isValidReason(reason)) {
            return Tasks.forException(new IllegalArgumentException("신고 대상을 확인하세요."));
        }

        String trimmedDetail = detail == null ? "" : detail.trim();
        if (trimmedDetail.length() > MAX_DETAIL_LENGTH) {
            trimmedDetail = trimmedDetail.substring(0, MAX_DETAIL_LENGTH);
        }

        final String reportDocId = TARGET_RATING.equals(targetType)
                ? uid + "_rating_" + trimmedRatingId
                : uid + "_comment_" + trimmedRatingId + "_" + trimmedTargetId;
        final DocumentReference reportRef = db.collection(FirestorePaths.REPORTS).document(reportDocId);

        final Map<String, Object> payload = new HashMap<>();
        payload.put("reporterId", uid);
        payload.put("targetType", targetType);
        payload.put("targetId", trimmedTargetId);
        payload.put("ratingId", trimmedRatingId);
        payload.put("videoId", videoId == null ? "" : videoId.trim());
        payload.put("targetAuthorId", trimmedAuthorId);
        payload.put("reason", reason);
        payload.put("detail", trimmedDetail);
        payload.put("createdAt", FieldValue.serverTimestamp());

        Log.d(TAG, "신고 요청: type=" + targetType + ", reason=" + reason);
        return reportRef.get().continueWithTask(checkTask -> {
            if (!checkTask.isSuccessful()) {
                Exception error = checkTask.getException();
                return Tasks.forException(error != null ? error : new IllegalStateException("신고 확인 실패"));
            }
            DocumentSnapshot existing = checkTask.getResult();
            if (existing != null && existing.exists()) {
                Log.d(TAG, "이미 신고한 대상: type=" + targetType);
                return Tasks.forResult(ReportOutcome.ALREADY_REPORTED);
            }
            return reportRef.set(payload).continueWith(saveTask -> {
                if (!saveTask.isSuccessful()) {
                    Exception error = saveTask.getException();
                    throw error != null ? error : new IllegalStateException("신고 저장 실패");
                }
                Log.d(TAG, "신고 저장 완료: type=" + targetType + ", reason=" + reason);
                return ReportOutcome.SUBMITTED;
            });
        });
    }

    private CollectionReference userCollection(@NonNull String uid, @NonNull String name) {
        return db.collection(FirestorePaths.USERS).document(uid).collection(name);
    }

    @Nullable
    private static String currentUid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? null : user.getUid();
    }

    private static void resetCacheIfAccountChanged(@NonNull String uid) {
        if (!uid.equals(cacheUid)) {
            cacheUid = uid;
            hiddenLoaded = false;
            hiddenRatingCache.clear();
            hiddenCommentCache.clear();
            lastBlockedCache.clear();
        }
    }
}
