package com.example.viewit.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.R;
import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.RatedVideoItem;
import com.example.viewit.data.model.Rating;
import com.example.viewit.data.model.Video;
import com.example.viewit.ui.common.TimeAgoFormat;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 받은 알림 목록 (피드 상단 종 → NotificationsActivity).
// 내 평가에 달린 좋아요·댓글을 모아 최신순으로 보여 준다. 서버에 따로 저장하지 않고, 내 평가의
// likes·comments를 직접 읽어 만든다 (서버 함수를 배포하기 전에도 동작).
// - 내가 내 평가에 누른 것, 내가 차단한 사람의 반응은 뺀다
// - 마지막으로 목록을 연 시각을 기기에 저장해서, 그 뒤에 생긴 게 있으면 종에 빨간 점을 띄운다
public class NotificationInboxRepository {

    private static final int MAX_RATINGS = 30;      // 최근 평가 30개까지 본다
    private static final int PER_RATING = 20;       // 평가마다 최근 반응 20개
    private static final int MAX_ITEMS = 50;
    private static final int MAX_IDS_PER_QUERY = 30;   // whereIn 한도
    private static final String PREFS = "notification_inbox";
    private static final String KEY_SEEN_AT = "seenAt_";

    public interface Callback {
        void onLoaded(@NonNull List<RatedVideoItem> items, @Nullable Date newest);

        void onError(@NonNull Exception error);
    }

    // 반응 하나 (좋아요 또는 댓글)
    private static final class Reaction {
        final Rating rating;
        final String actorId;
        final boolean comment;
        final String text;          // 댓글 내용
        final String authorName;    // 댓글에 저장된 이름 (좋아요는 null → 프로필에서 찾음)
        final Date at;

        Reaction(Rating rating, String actorId, boolean comment, String text, String authorName, Date at) {
            this.rating = rating;
            this.actorId = actorId;
            this.comment = comment;
            this.text = text;
            this.authorName = authorName;
            this.at = at;
        }
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final VideoRepository videoRepository = new VideoRepository();
    private final BlockRepository blockRepository = new BlockRepository();

    public void load(@NonNull Context context, @NonNull String uid, @NonNull Callback callback) {
        Context app = context.getApplicationContext();
        Task<QuerySnapshot> ratingsTask = db.collection(FirestorePaths.RATINGS)
            .whereEqualTo("userId", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(MAX_RATINGS)
            .get();
        Task<Set<String>> blockedTask = blockRepository.blockedIdsTask(uid);

        Tasks.whenAllComplete(ratingsTask, blockedTask).addOnCompleteListener(done -> {
            if (!ratingsTask.isSuccessful()) {
                callback.onError(orDefault(ratingsTask.getException()));
                return;
            }
            Set<String> blocked = blockedTask.isSuccessful() ? blockedTask.getResult() : new HashSet<>();
            List<Rating> ratings = new ArrayList<>();
            for (DocumentSnapshot doc : ratingsTask.getResult().getDocuments()) {
                Rating rating = doc.toObject(Rating.class);
                // 반응이 하나도 없는 평가는 읽지 않는다 (읽기 수 절약)
                if (rating != null && (rating.getLikeCount() > 0 || rating.getCommentCount() > 0)) {
                    rating.setId(doc.getId());
                    ratings.add(rating);
                }
            }
            loadReactions(app, uid, ratings, blocked, callback);
        });
    }

    private void loadReactions(Context app, String uid, List<Rating> ratings, Set<String> blocked, Callback callback) {
        List<Task<QuerySnapshot>> likeTasks = new ArrayList<>();
        List<Task<QuerySnapshot>> commentTasks = new ArrayList<>();
        for (Rating rating : ratings) {
            likeTasks.add(db.collection(FirestorePaths.RATINGS).document(rating.getId())
                .collection(FirestorePaths.LIKES)
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(PER_RATING).get());
            commentTasks.add(db.collection(FirestorePaths.RATINGS).document(rating.getId())
                .collection(FirestorePaths.COMMENTS)
                .orderBy("createdAt", Query.Direction.DESCENDING).limit(PER_RATING).get());
        }
        List<Task<?>> all = new ArrayList<>(likeTasks);
        all.addAll(commentTasks);
        Tasks.whenAllComplete(all).addOnCompleteListener(done -> {
            List<Reaction> reactions = new ArrayList<>();
            for (int i = 0; i < ratings.size(); i++) {
                Rating rating = ratings.get(i);
                if (likeTasks.get(i).isSuccessful()) {
                    for (DocumentSnapshot doc : likeTasks.get(i).getResult().getDocuments()) {
                        String actor = doc.getString("userId");
                        if (TextUtils.isEmpty(actor)) actor = doc.getId();   // 좋아요 문서 ID = 누른 사람 uid
                        add(reactions, uid, blocked, new Reaction(rating, actor, false, null, null,
                            toDate(doc.getTimestamp("createdAt"))));
                    }
                }
                if (commentTasks.get(i).isSuccessful()) {
                    for (DocumentSnapshot doc : commentTasks.get(i).getResult().getDocuments()) {
                        add(reactions, uid, blocked, new Reaction(rating, doc.getString("userId"), true,
                            doc.getString("content"), doc.getString("authorName"),
                            toDate(doc.getTimestamp("createdAt"))));
                    }
                }
            }
            reactions.sort((a, b) -> b.at.compareTo(a.at));
            List<Reaction> top = reactions.size() > MAX_ITEMS ? reactions.subList(0, MAX_ITEMS) : reactions;
            loadNamesAndVideos(app, new ArrayList<>(top), callback);
        });
    }

    private static void add(List<Reaction> out, String uid, Set<String> blocked, Reaction r) {
        if (TextUtils.isEmpty(r.actorId) || r.actorId.equals(uid) || blocked.contains(r.actorId) || r.at == null) {
            return;
        }
        out.add(r);
    }

    // 좋아요한 사람 이름(프로필)과 영상 제목·썸네일을 한 번에 받아 줄을 만든다
    private void loadNamesAndVideos(Context app, List<Reaction> reactions, Callback callback) {
        if (reactions.isEmpty()) {
            callback.onLoaded(new ArrayList<>(), null);
            return;
        }
        List<String> actorIds = new ArrayList<>();
        List<String> videoIds = new ArrayList<>();
        for (Reaction r : reactions) {
            if (r.authorName == null && !actorIds.contains(r.actorId)) actorIds.add(r.actorId);
            if (!videoIds.contains(r.rating.getVideoId())) videoIds.add(r.rating.getVideoId());
        }
        List<Task<QuerySnapshot>> userTasks = new ArrayList<>();
        for (int start = 0; start < actorIds.size(); start += MAX_IDS_PER_QUERY) {
            List<String> chunk = actorIds.subList(start, Math.min(start + MAX_IDS_PER_QUERY, actorIds.size()));
            userTasks.add(db.collection(FirestorePaths.USERS)
                .whereIn(FieldPath.documentId(), new ArrayList<>(chunk)).get());
        }
        Tasks.whenAllComplete(userTasks).addOnCompleteListener(done -> {
            Map<String, String> names = new HashMap<>();
            for (Task<QuerySnapshot> task : userTasks) {
                if (!task.isSuccessful()) continue;
                for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                    names.put(doc.getId(), doc.getString("displayName"));
                }
            }
            videoRepository.getVideos(videoIds, new VideoRepository.Callback<List<Video>>() {
                @Override
                public void onSuccess(List<Video> videos) {
                    Map<String, Video> byId = new HashMap<>();
                    for (Video v : videos) byId.put(v.getVideoId(), v);
                    callback.onLoaded(toItems(app, reactions, names, byId), reactions.get(0).at);
                }

                @Override
                public void onError(@NonNull Exception error) {
                    callback.onLoaded(toItems(app, reactions, names, new HashMap<>()), reactions.get(0).at);
                }
            });
        });
    }

    // 한 줄: 썸네일 + "도도님이 내 평가를 좋아해요" + "영상 제목 · 3분 전" (댓글이면 "“내용” · 3분 전")
    private static List<RatedVideoItem> toItems(Context app, List<Reaction> reactions, Map<String, String> names,
                                                Map<String, Video> videos) {
        Date now = new Date();
        List<RatedVideoItem> items = new ArrayList<>();
        for (Reaction r : reactions) {
            String name = r.authorName != null ? r.authorName : names.get(r.actorId);
            if (TextUtils.isEmpty(name)) name = app.getString(R.string.notifications_someone);
            Video video = videos.get(r.rating.getVideoId());
            String videoTitle = video != null && !TextUtils.isEmpty(video.getTitle())
                ? video.getTitle() : app.getString(R.string.rated_unknown_video);
            String thumbnail = video != null && !TextUtils.isEmpty(video.getThumbnailUrl())
                ? video.getThumbnailUrl() : "https://i.ytimg.com/vi/" + r.rating.getVideoId() + "/hqdefault.jpg";
            String when = TimeAgoFormat.format(app, r.at, now);
            String title = app.getString(r.comment ? R.string.notifications_comment_title
                : R.string.notifications_like_title, name);
            String meta = r.comment && !TextUtils.isEmpty(r.text)
                ? app.getString(R.string.notifications_comment_meta, r.text.trim(), when)
                : app.getString(R.string.notifications_like_meta, videoTitle, when);
            items.add(new RatedVideoItem(r.rating.getVideoId(), r.rating.getCategoryId(), title, thumbnail,
                meta, 0, r.at));
        }
        return items;
    }

    // ---------- 읽음 표시 (종의 빨간 점) ----------

    // 알림 목록을 열었을 때: 가장 최근 반응 시각까지 본 것으로 기록 (계정마다 따로)
    public static void markSeen(@NonNull Context context, @NonNull String uid, @Nullable Date newest) {
        long at = Math.max(newest == null ? 0 : newest.getTime(), getSeenAt(context, uid));
        prefs(context).edit().putLong(KEY_SEEN_AT + uid, at).apply();
    }

    public static boolean hasUnread(@NonNull Context context, @NonNull String uid, @Nullable Date newest) {
        return newest != null && newest.getTime() > getSeenAt(context, uid);
    }

    private static long getSeenAt(Context context, String uid) {
        return prefs(context).getLong(KEY_SEEN_AT + uid, 0);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Nullable
    private static Date toDate(@Nullable Timestamp t) {
        return t == null ? null : t.toDate();
    }

    private static Exception orDefault(@Nullable Exception e) {
        return e != null ? e : new IllegalStateException("load failed");
    }
}
