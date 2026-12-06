package com.example.viewit.ui.profile;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.core.widget.TextViewCompat;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.example.viewit.R;
import com.example.viewit.data.TasteRepository;
import com.example.viewit.data.youtube.ChannelInfo;
import com.example.viewit.data.youtube.YouTubeApi;
import com.example.viewit.data.youtube.YouTubeException;
import com.example.viewit.databinding.FragmentProfileTasteBinding;
import com.example.viewit.databinding.ItemTasteChannelBinding;
import com.example.viewit.ui.common.TagCloudView;
import com.example.viewit.ui.common.ViewCountFormat;
import com.example.viewit.ui.onboarding.TopicCatalog;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// 프로필 "성향" 탭. 공개 평가로 계산한 평가 성향을 보여 준다 (TasteRepository).
// 다른 사람 프로필이면 나와의 취향 일치도도 보여 준다.
public class ProfileTasteFragment extends Fragment {

    private static final String TAG = "ProfileTaste";
    private static final String ARG_UID = "uid";
    private static final double GENEROUS = 4.0;   // 평균이 이 이상이면 "후하게"
    private static final double STRICT = 2.5;     // 이 이하면 "깐깐하게"

    private FragmentProfileTasteBinding binding;
    private final TasteRepository repository = new TasteRepository();
    private String uid;

    public static ProfileTasteFragment newInstance(String uid) {
        ProfileTasteFragment fragment = new ProfileTasteFragment();
        Bundle args = new Bundle();
        args.putString(ARG_UID, uid);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentProfileTasteBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        uid = getArguments() == null ? null : getArguments().getString(ARG_UID);
        binding.tasteEmpty.emptyIcon.setImageResource(R.drawable.ic_insights);
        binding.tasteEmpty.emptyAction.setVisibility(View.GONE);
        // 처음 계산은 onResume에서 (탭이 보일 때)
    }

    // 평가를 고치고 돌아오거나 프로필을 당겨서 새로고침할 때 다시 계산
    @Override
    public void onResume() {
        super.onResume();
        reload();
    }

    public void reload() {
        if (binding == null || uid == null) return;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        String viewer = user == null ? null : user.getUid();
        binding.tasteLoading.setVisibility(View.VISIBLE);
        repository.load(uid, viewer, new TasteRepository.Callback() {
            @Override
            public void onLoaded(@NonNull TasteRepository.Taste taste) {
                if (binding == null) return;
                binding.tasteLoading.setVisibility(View.GONE);
                if (taste.count == 0) {
                    showEmpty(R.string.taste_empty_title, R.string.taste_empty_message);
                } else {
                    show(taste, viewer != null && !viewer.equals(uid));
                }
            }

            @Override
            public void onError(@NonNull Exception error) {
                Log.w(TAG, "taste load failed", error);
                if (binding == null) return;
                binding.tasteLoading.setVisibility(View.GONE);
                showEmpty(R.string.taste_load_failed, 0);
            }
        });
    }

    private void show(TasteRepository.Taste taste, boolean showMatch) {
        binding.tasteEmpty.getRoot().setVisibility(View.GONE);
        binding.tasteScroll.setVisibility(View.VISIBLE);

        // 한 줄 요약
        int summary = taste.average >= GENEROUS ? R.string.taste_generous
            : taste.average <= STRICT ? R.string.taste_strict : R.string.taste_balanced;
        binding.tasteSummary.setText(summary);
        binding.tasteSummaryMeta.setText(getString(R.string.taste_summary_meta,
            String.format(Locale.KOREA, "%.1f", taste.average), taste.count));

        // 나와의 취향
        binding.tasteMatchSection.setVisibility(showMatch ? View.VISIBLE : View.GONE);
        if (showMatch) {
            binding.tasteMatch.setText(taste.matchPercent < 0
                ? getString(R.string.taste_match_none)
                : getString(R.string.taste_match, taste.commonCount, taste.matchPercent));
        }

        // 별점 분포 (영상 상세와 같은 컴포넌트). 프로필에서는 아래 안내 문장을 숨긴다
        binding.tasteStats.setFooterVisible(false);
        binding.tasteStats.setStats(taste.average, taste.count, taste.distribution);

        // 선호 태그 구름 (공개 평가 10개 이상, 높게 평가한 영상의 #해시태그)
        List<TagCloudView.Tag> tags = new ArrayList<>();
        for (TasteRepository.Share share : taste.tags) {
            tags.add(new TagCloudView.Tag(share.key, share.percent));
        }
        binding.tasteTags.setTags(tags);
        binding.tasteTags.setVisibility(tags.isEmpty() ? View.GONE : View.VISIBLE);
        if (taste.count < TasteRepository.MIN_RATINGS_FOR_TAGS) {
            binding.tasteTagsHint.setText(getString(R.string.taste_tags_need_more,
                TasteRepository.MIN_RATINGS_FOR_TAGS, taste.count));
            binding.tasteTagsHint.setVisibility(View.VISIBLE);
        } else if (tags.isEmpty()) {
            binding.tasteTagsHint.setText(R.string.taste_tags_none);
            binding.tasteTagsHint.setVisibility(View.VISIBLE);
        } else {
            binding.tasteTagsHint.setVisibility(View.GONE);
        }

        // 자주 평가하는 카테고리: 이름 · 비율 + 막대
        binding.tasteCategories.removeAllViews();
        for (TasteRepository.Share share : taste.categories) {
            addCategoryRow(categoryName(share.key), share.percent);
        }

        // 좋아하는 채널: 제목 오른쪽에 기준, 아래에 영상 상세와 같은 모양의 채널 카드 (장주원, 2026-12-06)
        binding.tasteChannelsHint.setText(showMatch
            ? R.string.taste_channels_hint_other : R.string.taste_channels_hint_mine);
        binding.tasteChannels.removeAllViews();
        binding.tasteChannelsNone.setVisibility(taste.channels.isEmpty() ? View.VISIBLE : View.GONE);
        for (TasteRepository.Share share : taste.channels) {
            addChannelCard(share.key, taste.channelTitles.get(share.key), share.count);
        }
    }

    // 자주 평가하는 카테고리 한 줄 (장주원, 2026-12-06 다듬음):
    // 위에 이름(왼쪽)·비율(오른쪽 회색), 아래에 두껍고 양끝이 둥근 막대 (끝 점·틈 없음)
    private void addCategoryRow(String name, int percent) {
        LinearLayout labelRow = new LinearLayout(requireContext());
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setBaselineAligned(true);

        TextView label = new TextView(requireContext());
        TextViewCompat.setTextAppearance(label, R.style.TextAppearance_Viewit_Body);
        label.setText(name);
        labelRow.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView value = new TextView(requireContext());
        TextViewCompat.setTextAppearance(value, R.style.TextAppearance_Viewit_Meta);
        value.setText(getString(R.string.taste_percent, percent));
        labelRow.addView(value, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = getResources().getDimensionPixelSize(R.dimen.space_m);
        binding.tasteCategories.addView(labelRow, labelParams);

        int thickness = dp(10);
        LinearProgressIndicator bar = new LinearProgressIndicator(requireContext());
        bar.setMax(100);
        bar.setTrackThickness(thickness);
        bar.setTrackCornerRadius(thickness / 2);
        bar.setIndicatorTrackGapSize(0);
        bar.setTrackStopIndicatorSize(0);
        bar.setProgressCompat(percent, false);
        bar.setIndicatorColor(requireContext().getColor(R.color.brand_orange));
        bar.setTrackColor(requireContext().getColor(R.color.brand_orange_soft));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = getResources().getDimensionPixelSize(R.dimen.space_xs);
        binding.tasteCategories.addView(bar, barParams);
    }

    // 좋아하는 채널 카드 하나: 먼저 이름·"영상 N개"를 보여 주고, 채널 사진·구독자 수는 YouTube에서 받아 채운다
    // (채널마다 1유닛, 앱이 켜져 있는 동안 같은 채널은 다시 받지 않음. 못 받으면 기본 사진·"영상 N개" 그대로)
    private void addChannelCard(String channelId, @Nullable String title, int count) {
        ItemTasteChannelBinding card = ItemTasteChannelBinding.inflate(
            getLayoutInflater(), binding.tasteChannels, true);
        card.tasteChannelName.setText(title == null ? "" : title);
        card.tasteChannelMeta.setText(getString(R.string.taste_channel_count, count));
        YouTubeApi.getInstance().fetchChannel(channelId, new YouTubeApi.Callback<ChannelInfo>() {
            @Override
            public void onSuccess(ChannelInfo info) {
                if (binding == null || !isAdded()) return;
                Glide.with(ProfileTasteFragment.this)
                    .load(info.thumbnailUrl)
                    .placeholder(R.drawable.avatar_default)
                    .error(R.drawable.avatar_default)
                    .circleCrop()
                    .into(card.tasteChannelAvatar);
                if (info.subscriberCount != ChannelInfo.HIDDEN) {
                    String subscribers = getString(R.string.video_detail_subscribers,
                        ViewCountFormat.format(requireContext(), info.subscriberCount));
                    card.tasteChannelMeta.setText(getString(R.string.taste_channel_meta, subscribers, count));
                }
            }

            @Override
            public void onError(YouTubeException error) {
                Log.w(TAG, "채널 정보 조회 실패: " + error.getReason());
            }
        });
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // YouTube 카테고리 ID → 이름 (관심 주제 목록과 같은 이름). 모르는 ID는 "기타"
    private String categoryName(String categoryId) {
        for (int i = 0; i < TopicCatalog.IDS.length; i++) {
            if (TopicCatalog.IDS[i].equals(categoryId)) {
                return getString(TopicCatalog.NAMES[i]);
            }
        }
        return getString(R.string.taste_category_other);
    }

    private void showEmpty(@StringRes int title, @StringRes int message) {
        binding.tasteScroll.setVisibility(View.GONE);
        binding.tasteEmpty.getRoot().setVisibility(View.VISIBLE);
        binding.tasteEmpty.emptyTitle.setText(title);
        if (message == 0) {
            binding.tasteEmpty.emptyMessage.setVisibility(View.GONE);
        } else {
            binding.tasteEmpty.emptyMessage.setText(message);
            binding.tasteEmpty.emptyMessage.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
