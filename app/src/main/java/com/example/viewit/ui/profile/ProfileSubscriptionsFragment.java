package com.example.viewit.ui.profile;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.viewit.R;
import com.example.viewit.data.SubscriptionRepository;
import com.example.viewit.data.model.SubscribedChannel;
import com.example.viewit.databinding.FragmentProfileSubscriptionsBinding;
import com.google.firebase.firestore.FirebaseFirestoreException;

import java.util.List;

// 다른 사람 프로필 "구독 채널" 탭 (8.2). 주인이 올려 둔 users/{uid}/subscriptions 를 보여 준다.
// 공개 범위가 막으면 규칙이 거절해서 "공개하지 않았어요", 목록이 없으면 "연동하지 않았거나 없어요".
public class ProfileSubscriptionsFragment extends Fragment {

    private static final String TAG = "ProfileSubscriptions";
    private static final String ARG_UID = "uid";

    private FragmentProfileSubscriptionsBinding binding;
    private final SubscriptionRepository repository = new SubscriptionRepository();
    private SubscribedChannelAdapter adapter;
    private String uid;

    public static ProfileSubscriptionsFragment newInstance(String uid) {
        ProfileSubscriptionsFragment fragment = new ProfileSubscriptionsFragment();
        Bundle args = new Bundle();
        args.putString(ARG_UID, uid);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileSubscriptionsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        uid = getArguments() == null ? null : getArguments().getString(ARG_UID);
        adapter = new SubscribedChannelAdapter(this::openChannel);
        binding.subscriptionsList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.subscriptionsList.setAdapter(adapter);
        binding.subscriptionsEmpty.emptyIcon.setImageResource(R.drawable.ic_subscriptions);
        binding.subscriptionsEmpty.emptyAction.setVisibility(View.GONE);
        reload();
    }

    // 프로필을 당겨서 새로고침하거나, 팔로우가 바뀌었을 때(팔로워만 공개) 다시 읽는다
    public void reload() {
        if (binding == null || uid == null) return;
        binding.subscriptionsLoading.setVisibility(View.VISIBLE);
        repository.load(uid, new SubscriptionRepository.Callback<List<SubscribedChannel>>() {
            @Override
            public void onSuccess(List<SubscribedChannel> channels) {
                if (binding == null) return;
                binding.subscriptionsLoading.setVisibility(View.GONE);
                adapter.setChannels(channels);
                if (channels.isEmpty()) {
                    showEmpty(R.string.subscriptions_empty_title, R.string.subscriptions_empty_message);
                } else {
                    binding.subscriptionsEmpty.getRoot().setVisibility(View.GONE);
                    binding.subscriptionsList.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (binding == null) return;
                binding.subscriptionsLoading.setVisibility(View.GONE);
                adapter.setChannels(java.util.Collections.emptyList());
                boolean denied = error instanceof FirebaseFirestoreException
                    && ((FirebaseFirestoreException) error).getCode() == FirebaseFirestoreException.Code.PERMISSION_DENIED;
                if (denied) {
                    showEmpty(R.string.subscriptions_hidden_title, R.string.subscriptions_hidden_message);
                } else {
                    Log.w(TAG, "subscriptions load failed", error);
                    showEmpty(R.string.subscriptions_load_failed, 0);
                }
            }
        });
    }

    private void showEmpty(@StringRes int title, @StringRes int message) {
        binding.subscriptionsList.setVisibility(View.GONE);
        binding.subscriptionsEmpty.getRoot().setVisibility(View.VISIBLE);
        binding.subscriptionsEmpty.emptyTitle.setText(title);
        if (message == 0) {
            binding.subscriptionsEmpty.emptyMessage.setVisibility(View.GONE);
        } else {
            binding.subscriptionsEmpty.emptyMessage.setText(message);
            binding.subscriptionsEmpty.emptyMessage.setVisibility(View.VISIBLE);
        }
    }

    // 채널을 누르면 YouTube 앱(없으면 브라우저)에서 그 채널
    private void openChannel(SubscribedChannel channel) {
        Intent intent = new Intent(Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/channel/" + channel.getChannelId()));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Log.w(TAG, "no app to open channel", e);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
