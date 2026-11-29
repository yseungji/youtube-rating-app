package com.example.viewit.ui.profile;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.viewit.R;
import com.example.viewit.data.MyActivityRepository;
import com.example.viewit.data.model.RatedVideoItem;
import com.example.viewit.databinding.ActivityMyActivityBinding;
import com.example.viewit.ui.videodetail.VideoDetailActivity;
import com.google.android.material.tabs.TabLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;

// 설정 → 내 활동 (6.3). 탭 [좋아요한 평가 | 내가 쓴 댓글], 줄을 누르면 그 영상 상세.
public class MyActivityActivity extends AppCompatActivity {

    private static final int TAB_LIKED = 0;
    private static final int TAB_COMMENTS = 1;

    private ActivityMyActivityBinding binding;
    private final MyActivityRepository repository = new MyActivityRepository();
    private RatedVideoAdapter adapter;
    private String myUid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMyActivityBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            finish();
            return;
        }
        myUid = user.getUid();
        applySystemBarPadding();

        // ← 닫기, 목록 연결 (줄을 누르면 영상 상세)
        binding.activityBack.getRoot().setOnClickListener(v -> finish());
        adapter = new RatedVideoAdapter(item -> openVideo(item));
        binding.activityList.setLayoutManager(new LinearLayoutManager(this));
        binding.activityList.setAdapter(adapter);

        setupTabs();
    }

    // 줄을 누르면 그 영상 상세
    private void openVideo(RatedVideoItem item) {
        Intent intent = new Intent(this, VideoDetailActivity.class);
        intent.putExtra(VideoDetailActivity.EXTRA_VIDEO_ID, item.getVideoId());
        intent.putExtra(VideoDetailActivity.EXTRA_CATEGORY_ID, item.getCategoryId());
        startActivity(intent);
    }

    private void setupTabs() {
        binding.activityTabs.addTab(binding.activityTabs.newTab().setText(R.string.my_activity_tab_liked));
        binding.activityTabs.addTab(binding.activityTabs.newTab().setText(R.string.my_activity_tab_comments));
        binding.activityTabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                load(tab.getPosition());
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                load(tab.getPosition());
            }
        });
        load(TAB_LIKED);   // 첫 탭은 이미 선택돼 있어서 onTabSelected가 불리지 않는다
    }

    private void load(int tab) {
        binding.activityLoading.setVisibility(View.VISIBLE);
        binding.activityEmpty.setVisibility(View.GONE);
        MyActivityRepository.Callback callback = new MyActivityRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<RatedVideoItem> items) {
                if (isFinishing() || binding.activityTabs.getSelectedTabPosition() != tab) return;
                showItems(items, tab);
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (isFinishing() || binding.activityTabs.getSelectedTabPosition() != tab) return;
                showItems(new ArrayList<>(), tab);
                binding.activityEmpty.setText(R.string.my_activity_load_failed);
            }
        };
        if (tab == TAB_COMMENTS) {
            repository.loadMyComments(this, myUid, callback);
        } else {
            repository.loadLikedRatings(this, myUid, callback);
        }
    }

    private void showItems(List<RatedVideoItem> items, int tab) {
        binding.activityLoading.setVisibility(View.GONE);
        if (adapter != null) {
            adapter.setItems(items);
        }
        binding.activityEmpty.setText(tab == TAB_COMMENTS
            ? R.string.my_activity_empty_comments : R.string.my_activity_empty_liked);
        binding.activityEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void applySystemBarPadding() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
    }
}
