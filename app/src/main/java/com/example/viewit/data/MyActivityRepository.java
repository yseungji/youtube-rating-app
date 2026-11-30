package com.example.viewit.data;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;

import com.example.viewit.R;
import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.RatedVideoItem;
import com.example.viewit.data.model.Rating;
import com.example.viewit.data.model.Video;
import com.example.viewit.ui.common.RatingFormat;
import com.example.viewit.ui.common.TimeAgoFormat;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 설정 → 내 활동 (6.3): 내가 좋아요한 평가, 내가 쓴 댓글.
// 여러 평가에 흩어진 likes·comments를 컬렉션 그룹으로 한 번에 찾는다 (firestore.rules의 {path=**} 규칙,
// firestore.indexes.json의 COLLECTION_GROUP 색인 2개가 콘솔에 있어야 한다).
// 좋아요는 2026-11-28부터 저장되는 userId 칸으로 찾으므로, 그 전에 누른 좋아요는 목록에 없다.
public class MyActivityRepository {

    private static final String TAG = "MyActivity";
    private static final int LIMIT = 50;
    private static final int MAX_IDS_PER_QUERY = 30;   // whereIn 한도

    public interface Callback {
        void onLoaded(@NonNull List<RatedVideoItem> items);

        void onError(@NonNull Exception error);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final VideoRepository videoRepository = new VideoRepository();

    // 내가 좋아요한 평가 (최근 좋아요순). 한 줄: 영상 제목·썸네일, "★★★★☆ 4점 · 3일 전 좋아요"
    public void loadLikedRatings(@NonNull Context context, @NonNull String uid, @NonNull Callback callback) {
        Context app = context.getApplicationContext();
        db.collectionGroup(FirestorePaths.LIKES)
            .whereEqualTo("userId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(LIMIT)
            .get()
            .addOnSuccessListener(result -> {
                // 평가 좋아요만 (댓글 좋아요 ratings/…/comments/…/likes는 뺀다). 평가 ID → 좋아요 시각
                Map<String, Timestamp> likedAt = new LinkedHashMap<>();
                for (DocumentSnapshot doc : result.getDocuments()) {
                    DocumentReference rating = doc.getReference().getParent().getParent();
                    if (rating != null && FirestorePaths.RATINGS.equals(rating.getParent().getId())) {
                        likedAt.put(rating.getId(), doc.getTimestamp("createdAt"));
                    }
                }
                loadPublicRatings(new ArrayList<>(likedAt.keySet()), ratings ->
                    buildRows(app, likedAt, ratings, null, callback), callback);
            })
            .addOnFailureListener(e -> fail(e, callback));
    }

    // 내가 쓴 댓글 (최신순). 한 줄: 댓글을 단 평가의 영상 제목·썸네일, "“댓글” · 3일 전"
    public void loadMyComments(@NonNull Context context, @NonNull String uid, @NonNull Callback callback) {
        Context app = context.getApplicationContext();
        db.collectionGroup(FirestorePaths.COMMENTS)
            .whereEqualTo("userId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(LIMIT)
            .get()
            .addOnSuccessListener(result -> {
                Map<String, Timestamp> commentedAt = new LinkedHashMap<>();
                Map<String, String> contents = new HashMap<>();
                List<String> order = new ArrayList<>();
                int i = 0;
                for (DocumentSnapshot doc : result.getDocuments()) {
                    DocumentReference rating = doc.getReference().getParent().getParent();
                    if (rating == null) continue;
                    String key = rating.getId() + "#" + (i++);   // 한 평가에 댓글이 여럿이어도 줄마다
                    order.add(key);
                    commentedAt.put(key, doc.getTimestamp("createdAt"));
                    contents.put(key, doc.getString("content"));
                }
                List<String> ratingIds = new ArrayList<>();
                for (String key : order) {
                    String id = key.substring(0, key.indexOf('#'));
                    if (!ratingIds.contains(id)) ratingIds.add(id);
                }
                loadPublicRatings(ratingIds, ratings ->
                    buildRows(app, commentedAt, ratings, contents, callback), callback);
            })
            .addOnFailureListener(e -> fail(e, callback));
    }

    private interface RatingsLoaded {
        void onLoaded(Map<String, Rating> ratingsById);
    }

    // 평가 문서들 (공개 평가만 읽을 수 있어서 visibility 조건을 붙인다). 30개씩 나눠 읽는다
    private void loadPublicRatings(List<String> ratingIds, RatingsLoaded next, Callback callback) {
        if (ratingIds.isEmpty()) {
            next.onLoaded(new HashMap<>());
            return;
        }
        List<Task<QuerySnapshot>> chunks = new ArrayList<>();
        for (int start = 0; start < ratingIds.size(); start += MAX_IDS_PER_QUERY) {
            List<String> chunk = new ArrayList<>(ratingIds.subList(start, Math.min(start + MAX_IDS_PER_QUERY, ratingIds.size())));
            chunks.add(db.collection(FirestorePaths.RATINGS)
                .whereIn(FieldPath.documentId(), chunk)
                .whereEqualTo("visibility", Rating.VISIBILITY_PUBLIC)
                .get());
        }
        Tasks.whenAllSuccess(chunks)
            .addOnSuccessListener(results -> {
                Map<String, Rating> byId = new HashMap<>();
                for (Object r : results) {
                    for (DocumentSnapshot doc : ((QuerySnapshot) r).getDocuments()) {
                        Rating rating = doc.toObject(Rating.class);
                        if (rating != null) byId.put(doc.getId(), rating);
                    }
                }
                next.onLoaded(byId);
            })
            .addOnFailureListener(e -> fail(e, callback));
    }

    // keys: 좋아요는 평가 ID, 댓글은 "평가 ID#순번". comments가 null이면 좋아요 줄
    private void buildRows(Context context, Map<String, Timestamp> times, Map<String, Rating> ratings,
                           Map<String, String> comments, Callback callback) {
        List<String> videoIds = new ArrayList<>();
        for (Rating r : ratings.values()) {
            if (!videoIds.contains(r.getVideoId())) videoIds.add(r.getVideoId());
        }
        if (videoIds.isEmpty()) {
            callback.onLoaded(new ArrayList<>());
            return;
        }
        videoRepository.getVideos(videoIds, new VideoRepository.Callback<List<Video>>() {
            @Override
            public void onSuccess(List<Video> videos) {
                callback.onLoaded(toItems(context, times, ratings, comments, videos));
            }

            @Override
            public void onError(@NonNull Exception error) {
                Log.w(TAG, "video info failed", error);
                callback.onLoaded(toItems(context, times, ratings, comments, new ArrayList<>()));
            }
        });
    }

    private List<RatedVideoItem> toItems(Context context, Map<String, Timestamp> times, Map<String, Rating> ratings,
                                         Map<String, String> comments, List<Video> videos) {
        Map<String, Video> byVideo = new HashMap<>();
        for (Video v : videos) byVideo.put(v.getVideoId(), v);
        Date now = new Date();
        List<RatedVideoItem> items = new ArrayList<>();
        for (Map.Entry<String, Timestamp> entry : times.entrySet()) {
            String key = entry.getKey();
            String ratingId = key.contains("#") ? key.substring(0, key.indexOf('#')) : key;
            Rating rating = ratings.get(ratingId);
            if (rating == null) continue;   // 평가가 지워졌거나 비공개로 바뀜
            Video video = byVideo.get(rating.getVideoId());
            String title = video != null && !TextUtils.isEmpty(video.getTitle())
                ? video.getTitle() : context.getString(R.string.rated_unknown_video);
            String thumbnail = video != null && !TextUtils.isEmpty(video.getThumbnailUrl())
                ? video.getThumbnailUrl() : "https://i.ytimg.com/vi/" + rating.getVideoId() + "/hqdefault.jpg";
            Date at = entry.getValue() == null ? now : entry.getValue().toDate();
            String when = TimeAgoFormat.format(context, at, now);
            double score = rating.getScore();
            String meta = comments == null
                ? context.getString(R.string.my_activity_liked_meta,
                        RatingFormat.stars(score), RatingFormat.scoreNumber(score), when)
                : context.getString(R.string.my_activity_comment_meta, comments.get(key), when);
            items.add(new RatedVideoItem(rating.getVideoId(), rating.getCategoryId(), title, thumbnail, meta, score, at));
        }
        return items;
    }

    private void fail(Exception e, Callback callback) {
        // 색인이 콘솔에 아직 없으면 FAILED_PRECONDITION과 함께 만드는 링크가 Logcat에 찍힌다
        Log.w(TAG, "my activity load failed", e);
        callback.onError(e);
    }
}
