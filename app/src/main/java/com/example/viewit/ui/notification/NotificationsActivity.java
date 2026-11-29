package com.example.viewit.ui.notification;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.viewit.R;
import com.example.viewit.data.NotificationInboxRepository;
import com.example.viewit.data.model.RatedVideoItem;
import com.example.viewit.databinding.ActivityNotificationsBinding;
import com.example.viewit.ui.profile.RatedVideoAdapter;
import com.example.viewit.ui.videodetail.VideoDetailActivity;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.Date;
import java.util.List;

// 받은 알림 (피드 상단 종). 내 평가에 달린 좋아요·댓글을 최신순으로 보여 주고, 누르면 그 영상 상세.
// 아래로 당기면 새로고침. 열면 지금까지 온 것을 읽은 것으로 기록한다(종의 빨간 점이 꺼짐).
public class NotificationsActivity extends AppCompatActivity {

    private static final String TAG = "Notifications";

    private ActivityNotificationsBinding binding;
    private final NotificationInboxRepository repository = new NotificationInboxRepository();
    private RatedVideoAdapter adapter;
    private String myUid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityNotificationsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            finish();
            return;
        }
        myUid = user.getUid();
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        binding.notificationsBack.getRoot().setOnClickListener(v -> finish());
        adapter = new RatedVideoAdapter(item -> openVideo(item));
        binding.notificationsList.setLayoutManager(new LinearLayoutManager(this));
        binding.notificationsList.setAdapter(adapter);
        binding.notificationsRefresh.setOnRefreshListener(this::load);

        binding.notificationsLoading.setVisibility(View.VISIBLE);
        load();
    }

    private void load() {
        binding.notificationsEmpty.setVisibility(View.GONE);
        repository.load(this, myUid, new NotificationInboxRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<RatedVideoItem> items, @Nullable Date newest) {
                if (isFinishing()) return;
                showItems(items, R.string.notifications_empty);
                NotificationInboxRepository.markSeen(NotificationsActivity.this, myUid, newest);
            }

            @Override
            public void onError(@NonNull Exception error) {
                Log.w(TAG, "notifications load failed", error);
                if (isFinishing()) return;
                showItems(java.util.Collections.emptyList(), R.string.notifications_load_failed);
            }
        });
    }

    private void showItems(List<RatedVideoItem> items, int emptyMessage) {
        binding.notificationsLoading.setVisibility(View.GONE);
        binding.notificationsRefresh.setRefreshing(false);
        adapter.setItems(items);
        binding.notificationsEmpty.setText(emptyMessage);
        binding.notificationsEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void openVideo(RatedVideoItem item) {
        Intent intent = new Intent(this, VideoDetailActivity.class);
        intent.putExtra(VideoDetailActivity.EXTRA_VIDEO_ID, item.getVideoId());
        intent.putExtra(VideoDetailActivity.EXTRA_CATEGORY_ID, item.getCategoryId());
        startActivity(intent);
    }
}
