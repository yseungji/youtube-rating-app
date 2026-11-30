package com.example.viewit.data;

import androidx.annotation.NonNull;

import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.SubscribedChannel;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// 구독 채널 목록 (8.2). users/{uid}/subscriptions/{channelId}.
// 주인 앱이 YouTube에서 받은 목록으로 통째로 바꾸고(replaceAll), 다른 사람 프로필의 구독 채널 탭에서 읽는다(load).
// 다른 사람이 읽을 수 있는지는 firestore.rules가 공개 범위(subscriptionVisibility)로 정한다.
public class SubscriptionRepository {

    public static final int MAX_CHANNELS = 200;
    private static final int BATCH_LIMIT = 400;

    public interface Callback<T> {
        void onSuccess(T result);

        void onError(@NonNull Exception error);
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    // ownerUid의 구독 채널 (YouTube 순서대로). 공개 범위가 막으면 onError(PERMISSION_DENIED)
    public void load(@NonNull String ownerUid, @NonNull Callback<List<SubscribedChannel>> callback) {
        collection(ownerUid).orderBy("order").limit(MAX_CHANNELS).get()
            .addOnSuccessListener(result -> {
                List<SubscribedChannel> list = new ArrayList<>();
                for (DocumentSnapshot doc : result.getDocuments()) {
                    SubscribedChannel channel = doc.toObject(SubscribedChannel.class);
                    if (channel != null) {
                        channel.setChannelId(doc.getId());
                        list.add(channel);
                    }
                }
                callback.onSuccess(list);
            })
            .addOnFailureListener(callback::onError);
    }

    // 내 구독 채널을 새 목록으로 통째로 바꾼다 (없어진 채널은 지움)
    public Task<Void> replaceAll(@NonNull String myUid, @NonNull List<SubscribedChannel> channels) {
        CollectionReference col = collection(myUid);
        return col.get().continueWithTask(task -> {
            Set<String> keep = new HashSet<>();
            for (SubscribedChannel c : channels) keep.add(c.getChannelId());
            List<WriteBatch> batches = new ArrayList<>();
            WriteBatch batch = db.batch();
            int count = 0;
            if (task.isSuccessful()) {
                for (DocumentSnapshot doc : task.getResult().getDocuments()) {
                    if (!keep.contains(doc.getId())) {
                        batch.delete(doc.getReference());
                        if (++count % BATCH_LIMIT == 0) { batches.add(batch); batch = db.batch(); }
                    }
                }
            }
            for (SubscribedChannel c : channels) {
                Map<String, Object> data = new HashMap<>();
                data.put("title", c.getTitle());
                data.put("thumbnailUrl", c.getThumbnailUrl());
                data.put("order", c.getOrder());
                data.put("updatedAt", FieldValue.serverTimestamp());
                batch.set(col.document(c.getChannelId()), data);
                if (++count % BATCH_LIMIT == 0) { batches.add(batch); batch = db.batch(); }
            }
            batches.add(batch);
            List<Task<Void>> commits = new ArrayList<>();
            for (WriteBatch b : batches) commits.add(b.commit());
            return Tasks.whenAll(commits);
        });
    }

    // YouTube 연동을 해제하면 올려 둔 목록도 지운다
    public Task<Void> deleteAll(@NonNull String myUid) {
        return replaceAll(myUid, new ArrayList<>());
    }

    private CollectionReference collection(String uid) {
        return db.collection(FirestorePaths.USERS).document(uid).collection(FirestorePaths.SUBSCRIPTIONS);
    }
}
