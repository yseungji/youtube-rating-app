package com.example.viewit.ui.category;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.viewit.MainActivity;
import com.example.viewit.R;
import com.example.viewit.data.VideoCachePolicy;
import com.example.viewit.data.VideoRepository;
import com.example.viewit.data.model.Video;
import com.example.viewit.data.HiddenContentRepository;
import com.example.viewit.data.RecommendationRepository;
import com.example.viewit.data.youtube.YouTubeAccountRepository;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import android.widget.PopupMenu;
import com.example.viewit.data.youtube.YouTubeApi;
import com.example.viewit.data.youtube.YouTubeException;
import com.example.viewit.databinding.FragmentCategoryBinding;
import com.example.viewit.ui.common.YouTubeErrorMessage;
import com.google.android.material.chip.Chip;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 카테고리 탭 화면.
// 위쪽 카테고리 칩을 고르면 그 카테고리 영상을 목록으로 보여 주고, 영상을 누르면 영상 상세로 간다.
// - 인기순: 한국 YouTube 인기 차트. 30개씩 받고, 끝까지 내리면 다음 30개를 더 받는다
// - 평점순: 우리 앱 공개 평가의 평균 별점이 높은 순 (평가 수 가중치는 나중에)
// - 추천 칩(처음 선택): 내 선호 태그·자주 평가하는 카테고리로 인기 영상을 줄 세움 (RecommendationRepository)
// - 영상 줄 ⋮: 이 동영상 / 이 채널 관심 없음 (HiddenContentRepository, 모든 목록에서 거름)
// - 구독 채널 칩: YouTube 연동한 계정의 구독 채널 새 영상 (평가하기 탭에서 옮겨 옴, 같은 30분 캐시를 쓴다)
public class CategoryFragment extends Fragment {

    private FragmentCategoryBinding binding;
    private CategoryVideoAdapter adapter;
    private final List<Video> videos = new ArrayList<>();

    // 지금 고른 카테고리의 YouTube 카테고리 ID. "전체"면 null
    private String currentCategoryId;

    private final VideoRepository videoRepository = new VideoRepository();
    private final YouTubeAccountRepository youTubeAccountRepository = new YouTubeAccountRepository();
    private final HiddenContentRepository hiddenRepository = new HiddenContentRepository();
    private final RecommendationRepository recommendationRepository = new RecommendationRepository();
    // 인기순 다음 페이지 토큰. null이면 더 받을 게 없음(차트 끝이거나 평점순)
    private String nextPageToken;
    private boolean loadingMore;
    // 칩을 빨리 바꿔 응답이 늦게 도착해도 예전 요청 결과로 목록을 덮지 않도록 요청마다 번호를 붙인다
    private int requestId;
    private static final int MIN_VISIBLE = 10;   // 인기순에서 이보다 적게 보이면 다음 페이지를 이어 받는다

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentCategoryBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // 상단 돋보기 → 탐색 탭 (아래 탭 표시도 같이 옮겨진다)
        binding.categorySearch.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openTab(R.id.nav_search);
            }
        });

        adapter = new CategoryVideoAdapter(videos, this::showHideMenu);

        binding.categoryList.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.categoryList.setAdapter(adapter);
        // 줄 사이 얇은 구분선
        binding.categoryList.addItemDecoration(new androidx.recyclerview.widget.DividerItemDecoration(
            requireContext(), androidx.recyclerview.widget.DividerItemDecoration.VERTICAL));

        binding.categoryChipGroup.setOnCheckedStateChangeListener((chipGroup, checkIds) -> {
            if(checkIds.isEmpty()) return;
            Chip chip = chipGroup.findViewById(checkIds.get(0));
            currentCategoryId = (String) chip.getTag();
            setSubscribedMode(isSubscribedChip());   // 구독 채널은 정렬 칩이 필요 없다
            reload(false);
        });

        binding.categorySortGroup.setOnCheckedStateChangeListener((chipGroup, checkIds) -> {
            if(checkIds.isEmpty()) return;
            reload(false);
        });

        binding.categoryRefresh.setOnRefreshListener(() -> reload(true));
        // 롱폼/쇼츠: 이미 받은 목록을 다시 거르지 않고 새로 받는다 (인기순은 쇼츠가 적어서 페이지를 더 받을 수 있게)
        binding.categoryFormatGroup.setOnCheckedStateChangeListener((group, ids) -> {
            if (!ids.isEmpty()) reload(false);
        });

        setupLoadMore();
        // 관심 없음 목록을 먼저 읽고 첫 목록을 받는다 (숨긴 영상이 잠깐 보였다 사라지지 않게)
        hiddenRepository.ensureLoaded().addOnCompleteListener(t -> {
            if (binding != null) reload(false);
        });
    }

    // 지금 고른 칩·정렬에 맞게 목록을 다시 받는다. forceRefresh: 당겨서 새로고침 (구독 채널 30분 캐시 무시)
    private void reload(boolean forceRefresh) {
        if (isSubscribedChip()) {
            loadSubscribed(forceRefresh);
        } else if (isRecommendedChip()) {
            loadRecommended();
        } else if (binding.categorySortGroup.getCheckedChipId() == R.id.chip_sort_rating) {
            loadRating();
        } else {
            loadPopular();
        }
    }

    private boolean isSubscribedChip() {
        return binding.categoryChipGroup.getCheckedChipId() == R.id.chip_category_subscribed;
    }

    private boolean isRecommendedChip() {
        return binding.categorySortGroup.getCheckedChipId() == R.id.chip_sort_recommended;
    }

    private boolean showingShorts() {
        return binding.categoryFormatGroup.getCheckedChipId() == R.id.chip_format_shorts;
    }

    // 숨긴 것(관심 없음)과 지금 형식(롱폼/쇼츠)에 안 맞는 것을 뺀다
    private List<Video> visible(List<Video> list) {
        boolean shorts = showingShorts();
        List<Video> out = new ArrayList<>();
        for (Video v : HiddenContentRepository.filter(list)) {
            if (v.isShorts() == shorts) out.add(v);
        }
        return out;
    }

    // 지금 형식에 맞는 빈 목록 안내 (쇼츠면 "쇼츠가 없어요")
    private String emptyFor(String longFormMessage) {
        return showingShorts() ? getString(R.string.category_shorts_empty) : longFormMessage;
    }

    // 추천: 내 성향(선호 태그·자주 평가하는 카테고리)으로 인기 영상을 다시 줄 세운다 (RecommendationRepository)
    private void loadRecommended() {
        if (!binding.categoryRefresh.isRefreshing()) {
            binding.categoryLoading.setVisibility(View.VISIBLE);
        }
        binding.categoryMessage.setVisibility(View.GONE);
        nextPageToken = null;   // 추천은 한 번에 받는다
        loadingMore = false;
        int request = ++requestId;
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            loadPopular();
            return;
        }
        recommendationRepository.load(user.getUid(), currentCategoryId, new RecommendationRepository.Callback() {
            @Override
            public void onLoaded(@NonNull List<Video> result, boolean personalized) {
                if (binding == null || request != requestId) return;
                showVideos(result, request, emptyFor(getString(R.string.category_recommended_empty)));
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (binding == null || request != requestId) return;
                showVideos(new ArrayList<>(), request, YouTubeErrorMessage.of(requireContext(), error));
            }
        });
    }

    // ⋮ → 이 동영상 / 이 채널 관심 없음. 바로 목록에서 빼고, 아래 알림의 "실행 취소"로 되돌릴 수 있다
    private void showHideMenu(View anchor, Video video) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(0, 1, 0, R.string.hidden_video);
        if (video.getChannelId() != null && !video.getChannelId().isEmpty()) {
            menu.getMenu().add(0, 2, 1, R.string.hidden_channel);
        }
        menu.setOnMenuItemClickListener(item -> {
            boolean channel = item.getItemId() == 2;
            if (channel) hiddenRepository.hideChannel(video);
            else hiddenRepository.hideVideo(video);
            List<Video> left = visible(videos);
            videos.clear();
            videos.addAll(left);
            adapter.notifyDataSetChanged();
            Snackbar.make(binding.getRoot(), channel ? R.string.hidden_channel_done : R.string.hidden_video_done,
                    Snackbar.LENGTH_LONG)
                .setAction(R.string.hidden_undo, v -> {
                    hiddenRepository.unhide(channel, channel ? video.getChannelId() : video.getVideoId());
                    reload(false);
                })
                .show();
            return true;
        });
        menu.show();
    }

    // 구독 채널을 고르면 정렬 칩(인기순·평점순)은 의미가 없어서 숨긴다 (구독 영상은 최신 업로드순)
    private void setSubscribedMode(boolean subscribed) {
        if(subscribed)
            binding.categorySortGroup.setVisibility(View.GONE);
        else
            binding.categorySortGroup.setVisibility(View.VISIBLE);
    }

    // 구독 채널: 연동 여부를 먼저 보고, 연동했으면 구독 채널 새 영상을 받는다.
    // 메모리 캐시(30분)를 쓰므로 탭을 오가도 YouTube 사용량은 30분에 한 번만 든다
    private void loadSubscribed(boolean forceRefresh) {
        if (!binding.categoryRefresh.isRefreshing()) {
            binding.categoryLoading.setVisibility(View.VISIBLE);
        }
        binding.categoryMessage.setVisibility(View.GONE);
        nextPageToken = null;   // 구독 영상은 한 번에 받는다 (더 불러오기 없음)
        loadingMore = false;
        int request = ++requestId;

        youTubeAccountRepository.isConnected().addOnSuccessListener(connected -> {
            if (binding == null || request != requestId) {
                return;
            }
            if (!Boolean.TRUE.equals(connected)) {
                showVideos(new ArrayList<>(), request, getString(R.string.category_subscribed_connect));
                return;
            }
            youTubeAccountRepository.loadSubscriptionVideos(requireContext(), forceRefresh,
                    new YouTubeApi.Callback<List<Video>>() {
                        @Override
                        public void onSuccess(List<Video> result) {
                            if (binding == null || request != requestId) {
                                return;
                            }
                            showVideos(result, request, getString(R.string.category_subscribed_empty));
                        }

                        @Override
                        public void onError(YouTubeException error) {
                            if (binding == null || request != requestId) {
                                return;
                            }
                            String message = error.getReason() == YouTubeException.Reason.AUTH_REQUIRED
                                    ? getString(R.string.category_subscribed_connect)
                                    : YouTubeErrorMessage.of(requireContext(), error);
                            showVideos(new ArrayList<>(), request, message);
                        }
                    });
        });
    }

    // 목록을 새로 채운다. 비었으면 emptyMessage. 우리 앱 별점도 붙인다
    private void showVideos(List<Video> result, int request, String emptyMessage) {
        hideLoading();
        videos.clear();
        videos.addAll(visible(result));
        adapter.notifyDataSetChanged();
        binding.categoryList.scrollToPosition(0);
        if (videos.isEmpty()) {
            showMessage(emptyMessage);
        } else {
            attachRatings(new ArrayList<>(result), request);
        }
    }

    // 지금 고른 카테고리의 인기 차트 첫 페이지를 받아 목록을 새로 채운다
    private void loadPopular() {
        if (!binding.categoryRefresh.isRefreshing()) {
            binding.categoryLoading.setVisibility(View.VISIBLE);
        }
        binding.categoryMessage.setVisibility(View.GONE);
        nextPageToken = null;
        loadingMore = false;
        int request = ++requestId;

        YouTubeApi.getInstance().fetchPopularVideos(currentCategoryId, null, new YouTubeApi.Callback<YouTubeApi.PopularPage>() {
            @Override
            public void onSuccess(YouTubeApi.PopularPage page) {
                if (binding == null || request != requestId) {
                    return; // 화면이 사라졌거나 그 사이 다른 칩을 골랐으면 무시
                }
                hideLoading();
                videos.clear();
                videos.addAll(visible(page.videos));
                nextPageToken = page.nextPageToken;
                adapter.notifyDataSetChanged();
                binding.categoryList.scrollToPosition(0);
                attachRatings(page.videos, request);
                fillUpOrShowEmpty();
            }

            @Override
            public void onError(YouTubeException error) {
                if (binding == null || request != requestId) {
                    return;
                }
                hideLoading();
                videos.clear();
                adapter.notifyDataSetChanged();
                showMessage(YouTubeErrorMessage.of(requireContext(), error));
            }
        });
    }

    // 거른 뒤(쇼츠만 등) 너무 적으면 다음 페이지를 이어 받고, 차트 끝인데도 비었으면 안내
    private void fillUpOrShowEmpty() {
        if (videos.size() < MIN_VISIBLE && nextPageToken != null) {
            loadMorePopular();
        } else if (videos.isEmpty()) {
            showMessage(emptyFor(getString(R.string.category_empty)));
        }
    }

    // 인기순 다음 페이지를 받아 목록 끝에 붙인다. 실패하면 조용히 멈추고, 다시 내리면 다시 시도한다
    private void loadMorePopular() {
        if (loadingMore || nextPageToken == null) {
            return;
        }
        loadingMore = true;
        int request = requestId;
        YouTubeApi.getInstance().fetchPopularVideos(currentCategoryId, nextPageToken, new YouTubeApi.Callback<YouTubeApi.PopularPage>() {
            @Override
            public void onSuccess(YouTubeApi.PopularPage page) {
                if (binding == null || request != requestId) {
                    return;
                }
                loadingMore = false;
                int start = videos.size();
                videos.addAll(visible(page.videos));
                nextPageToken = page.nextPageToken;
                adapter.notifyItemRangeInserted(start, videos.size() - start);
                attachRatings(page.videos, request);
                fillUpOrShowEmpty();
            }

            @Override
            public void onError(YouTubeException error) {
                if (request == requestId) {
                    loadingMore = false;
                }
            }
        });
    }

    // 목록 끝에서 3줄 안쪽까지 내려오면 인기순 다음 페이지를 받는다
    private void setupLoadMore() {
        binding.categoryList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy <= 0) {
                    return;
                }
                LinearLayoutManager layoutManager = (LinearLayoutManager) recyclerView.getLayoutManager();
                if (layoutManager != null
                        && layoutManager.findLastVisibleItemPosition() >= videos.size() - 3) {
                    loadMorePopular();
                }
            }
        });
    }

    // 인기순 영상에 우리 앱 평균 별점·평가 수를 붙인다 (videos에 저장된 값만 읽음, YouTube 사용량 0)
    private void attachRatings(List<Video> pageVideos, int request) {
        List<String> ids = new ArrayList<>();
        for (Video video : pageVideos) {
            ids.add(video.getVideoId());
        }
        videoRepository.getSavedVideos(ids, new VideoRepository.Callback<Map<String, Video>>() {
            @Override
            public void onSuccess(Map<String, Video> saved) {
                if (binding == null || request != requestId) {
                    return;
                }
                for (Video video : pageVideos) {
                    VideoCachePolicy.copyStats(saved.get(video.getVideoId()), video);
                }
                adapter.notifyDataSetChanged();
            }

            @Override
            public void onError(@NonNull Exception error) {
                // 별점을 못 붙여도 목록은 그대로 둔다 ("아직 평가 없음"으로 보임)
            }
        });
    }

    // 지금 고른 카테고리의 평점순 목록을 받아 목록을 새로 채운다
    private void loadRating() {
        if (!binding.categoryRefresh.isRefreshing()) {
            binding.categoryLoading.setVisibility(View.VISIBLE);
        }
        binding.categoryMessage.setVisibility(View.GONE);
        nextPageToken = null; // 평점순은 평가된 영상을 한 번에 모두 받는다 (더 불러오기 없음)
        int request = ++requestId;

        videoRepository.getTopRatedVideos(currentCategoryId, new VideoRepository.Callback<List<Video>>() {
            @Override
            public void onSuccess(List<Video> result) {
                if (binding == null || request != requestId) {
                    return;
                }
                hideLoading();
                videos.clear();
                videos.addAll(visible(result));
                adapter.notifyDataSetChanged();
                binding.categoryList.scrollToPosition(0);
                if (videos.isEmpty()) {
                    showMessage(emptyFor(getString(R.string.category_rating_empty)));
                }
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (binding == null || request != requestId) {
                    return;
                }
                hideLoading();
                videos.clear();
                adapter.notifyDataSetChanged();
                showMessage(YouTubeErrorMessage.of(requireContext(), error));
            }
        });
    }

    // 목록 대신 안내 문구(빈 목록·오류·준비 중)를 보여 준다
    private void showMessage(String message) {
        binding.categoryMessage.setText(message);
        binding.categoryMessage.setVisibility(View.VISIBLE);
    }

    private void hideLoading() {
        binding.categoryLoading.setVisibility(View.GONE);
        binding.categoryRefresh.setRefreshing(false);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
