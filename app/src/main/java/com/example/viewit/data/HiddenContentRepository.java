package com.example.viewit.data;

import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.Video;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 관심 없음 (카테고리 ⋮): 이 동영상 / 이 채널을 목록에서 안 보이게 한다.
// users/{uid}/hiddenVideos/{videoId} { title, createdAt }, users/{uid}/hiddenChannels/{channelId} { title, createdAt }
// 본인만 읽고 쓴다(규칙의 users 하위 컬렉션 본인 규칙). 목록을 거를 때마다 읽지 않도록 메모리에 들고 있는다.
public final class HiddenContentRepository {

    // 숨긴 것 하나 (설정 → 관심 없음 목록에서 되돌리기)
    public static final class Item {
        public final boolean channel;
        public final String id;
        public final String title;

        Item(boolean channel, String id, String title) {
            this.channel = channel;
            this.id = id;
            this.title = title;
        }
    }

    private static String cacheUid;
    private static final Map<String, String> hiddenVideos = new LinkedHashMap<>();    // ID → 제목
    private static final Map<String, String> hiddenChannels = new LinkedHashMap<>();  // ID → 채널 이름
    private static boolean loaded;

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    // 처음 한 번 Firestore에서 읽어 메모리에 둔다 (계정이 바뀌면 다시)
    public Task<Void> ensureLoaded() {
        String uid = uid();
        if (uid == null) {
            return Tasks.forResult(null);
        }
        if (loaded && uid.equals(cacheUid)) {
            return Tasks.forResult(null);
        }
        Task<QuerySnapshot> videosTask = collection(uid, FirestorePaths.HIDDEN_VIDEOS).get();
        Task<QuerySnapshot> channelsTask = collection(uid, FirestorePaths.HIDDEN_CHANNELS).get();
        return Tasks.whenAllComplete(videosTask, channelsTask).continueWith(task -> {
            synchronized (HiddenContentRepository.class) {
                hiddenVideos.clear();
                hiddenChannels.clear();
                if (videosTask.isSuccessful()) {
                    for (DocumentSnapshot doc : videosTask.getResult().getDocuments()) {
                        hiddenVideos.put(doc.getId(), doc.getString("title"));
                    }
                }
                if (channelsTask.isSuccessful()) {
                    for (DocumentSnapshot doc : channelsTask.getResult().getDocuments()) {
                        hiddenChannels.put(doc.getId(), doc.getString("title"));
                    }
                }
                cacheUid = uid;
                loaded = videosTask.isSuccessful() && channelsTask.isSuccessful();
            }
            return null;
        });
    }

    public static synchronized boolean isHidden(@NonNull Video video) {
        return hiddenVideos.containsKey(video.getVideoId())
            || (!TextUtils.isEmpty(video.getChannelId()) && hiddenChannels.containsKey(video.getChannelId()));
    }

    // 숨긴 것을 뺀 새 목록
    @NonNull
    public static List<Video> filter(@NonNull List<Video> videos) {
        List<Video> visible = new ArrayList<>();
        for (Video v : videos) {
            if (!isHidden(v)) visible.add(v);
        }
        return visible;
    }

    public void hideVideo(@NonNull Video video) {
        String uid = uid();
        if (uid == null || TextUtils.isEmpty(video.getVideoId())) return;
        synchronized (HiddenContentRepository.class) {
            hiddenVideos.put(video.getVideoId(), video.getTitle());
        }
        collection(uid, FirestorePaths.HIDDEN_VIDEOS).document(video.getVideoId()).set(data(video.getTitle()));
    }

    public void hideChannel(@NonNull Video video) {
        String uid = uid();
        if (uid == null || TextUtils.isEmpty(video.getChannelId())) return;
        synchronized (HiddenContentRepository.class) {
            hiddenChannels.put(video.getChannelId(), video.getChannelTitle());
        }
        collection(uid, FirestorePaths.HIDDEN_CHANNELS).document(video.getChannelId()).set(data(video.getChannelTitle()));
    }

    public void unhide(boolean channel, @NonNull String id) {
        String uid = uid();
        if (uid == null) return;
        synchronized (HiddenContentRepository.class) {
            (channel ? hiddenChannels : hiddenVideos).remove(id);
        }
        collection(uid, channel ? FirestorePaths.HIDDEN_CHANNELS : FirestorePaths.HIDDEN_VIDEOS).document(id).delete();
    }

    // 설정 → 관심 없음 목록 (채널 먼저, 그다음 동영상)
    @NonNull
    public static synchronized List<Item> items() {
        List<Item> list = new ArrayList<>();
        for (Map.Entry<String, String> e : hiddenChannels.entrySet()) list.add(new Item(true, e.getKey(), e.getValue()));
        for (Map.Entry<String, String> e : hiddenVideos.entrySet()) list.add(new Item(false, e.getKey(), e.getValue()));
        return list;
    }

    private static Map<String, Object> data(String title) {
        Map<String, Object> data = new HashMap<>();
        data.put("title", title == null ? "" : title);
        data.put("createdAt", FieldValue.serverTimestamp());
        return data;
    }

    private CollectionReference collection(String uid, String name) {
        return db.collection(FirestorePaths.USERS).document(uid).collection(name);
    }

    private static String uid() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        return user == null ? null : user.getUid();
    }
}
