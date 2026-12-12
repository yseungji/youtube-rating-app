package com.example.viewit.ui.videodetail;

import static android.widget.Toast.LENGTH_SHORT;

import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import androidx.annotation.Nullable;
import com.example.viewit.ui.common.CategoryNames;
import com.example.viewit.data.youtube.ChannelInfo;
import com.bumptech.glide.Glide;
import android.util.Rational;
import android.os.Build;
import android.app.ActivityManager;
import android.app.PictureInPictureParams;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.OrientationEventListener;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.FragmentResultListener;
import androidx.paging.CombinedLoadStates;
import androidx.paging.LoadState;
import androidx.paging.PagingConfig;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.example.viewit.BuildConfig;
import com.example.viewit.MainActivity;
import com.example.viewit.R;
import com.example.viewit.data.ModerationRepository;
import com.example.viewit.data.RatingRepository;
import com.example.viewit.data.FollowingRatingsQuery;
import com.example.viewit.data.VideoRepository;
import com.example.viewit.data.WatchHistoryRepository;
import com.example.viewit.data.WatchLaterRepository;
import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.Rating;
import com.example.viewit.data.model.Video;
import com.example.viewit.data.youtube.VideoExtras;
import com.example.viewit.data.youtube.YouTubeApi;
import com.example.viewit.data.youtube.YouTubeException;
import com.example.viewit.databinding.ActivityVideoDetailBinding;
import com.example.viewit.databinding.DialogRatingDeleteBinding;
import com.example.viewit.databinding.ItemVideoDetailHeaderBinding;
import com.example.viewit.databinding.ItemVideoDetailStatusBinding;
import com.example.viewit.ui.comment.CommentBottomSheetFragment;
import com.example.viewit.ui.common.DurationFormat;
import com.example.viewit.ui.common.ViewCountFormat;
import com.example.viewit.ui.common.VideoPlayerView;
import com.example.viewit.ui.common.YouTubeErrorMessage;
import com.example.viewit.ui.common.YouTubeLinks;
import com.example.viewit.ui.moderation.ModerationOptionsBottomSheetFragment;
import com.example.viewit.ui.share.ShareRatingBottomSheetFragment;
import com.example.viewit.ui.watchlater.WatchLaterBottomSheetFragment;
import com.firebase.ui.firestore.paging.FirestorePagingOptions;
import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldPath;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.WriteBatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Figma 06 영상 상세: 공통 평가 패널을 표시하는 화면.
public class VideoDetailActivity extends AppCompatActivity {
    private static final String TAG = "VideoDetailActivity";
    public static final String EXTRA_VIDEO_ID = "videoId";
    public static final String EXTRA_CATEGORY_ID = "categoryId";
    public static final String EXTRA_RATING_CHANGED = "ratingChanged";
    // 목록에서 들어올 때: 그 목록에서 같은 종류(쇼츠끼리, 롱폼끼리) 영상 ID들 (‹ › 버튼·자동 재생 순서)
    public static final String EXTRA_PLAY_QUEUE = "playQueue";
    // true면 열자마자 재생 (자동 재생으로 다음 영상을 열 때)
    public static final String EXTRA_AUTOPLAY = "autoplay";
    private static final String PREFS_PLAYER = "player_prefs";
    private static final String PREF_SHORTS_AUTOPLAY = "shorts_autoplay";
    private static final String STATE_RATING_CHANGED = "detail.ratingChanged";
    private static final String STATE_RATING_DRAFT = "detail.ratingDraft";
    private static final String STATE_CATEGORY_ID = "detail.categoryId";
    private boolean ratingChanged;
    private boolean myRatingLoaded;
    private Bundle restoredRatingDraft;
    private ActivityVideoDetailBinding binding;
    private ItemVideoDetailHeaderBinding headerBinding;
    private ItemVideoDetailStatusBinding statusBinding;
    private String videoId;
    private String categoryId;
    private Video loadedVideo;
    private boolean ratingWriteInProgress;
    // 통계와 첫 페이지는 별도 요청이다. 둘 다 끝나야 당기기 로딩을 종료한다.
    private boolean publicStatisticsLoading;
    private boolean publicListRefreshing;
    private AlertDialog ratingDeleteDialog;
    private VideoDetailAdapter videoDetailAdapter;
    // 평가 목록 필터 (4.2 장주원): false = 전체 공개 평가, true = 내가 팔로우한 사람의 공개 평가
    private boolean followingOnly;
    private List<String> followingIds;   // 한 번 받으면 화면이 살아 있는 동안 재사용. null이면 아직 안 받음
    private final FollowingRatingsQuery followingRatingsQuery = new FollowingRatingsQuery();
    // 나중에 보낸 요청보다 먼저 보낸 요청이 늦게 도착해 화면을 덮는 것을 막는다.
    private int publicStatisticsRequest;
    private boolean fullscreenMode;
    private boolean shortsVideo;            // 세로 영상(쇼츠)이면 플레이어·전체화면·작은 창을 세로로
    private boolean browseAfterPip;         // "Viewit 둘러보기"(플레이어 끌어내리기)로 작은 창이 되면 앱 메인으로
    @Nullable
    private ArrayList<String> playQueue;  // 전/다음·자동 재생 순서. 목록 없이 들어오면 null (버튼·스위치 숨김)
    private int playIndex = -1;           // playQueue 안에서 지금 영상의 위치
    private String subscribersText = "";    // 채널 카드 둘째 줄
    private String viewsText = "";
    // 작은 창으로 떠 있는 상세 화면 (다른 영상을 열면 닫아서 플레이어가 둘 돌지 않게)
    private static java.lang.ref.WeakReference<VideoDetailActivity> pipActivity;
    // 플레이어 전체화면 버튼 (장주원): 버튼으로 들어간 전체화면인지, 들어가기 전에 세로였는지
    private boolean playerFullscreen;
    private boolean enteredFullscreenFromPortrait;
    private OnBackPressedCallback fullscreenBackCallback;
    private OrientationEventListener portraitReleaseListener;
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final WatchLaterRepository watchLaterRepository = new WatchLaterRepository();
    private final ModerationRepository moderationRepository = new ModerationRepository();
    private final Set<String> likeRequestsInFlight = new HashSet<>();
    private boolean watchLaterSaved;
    @Nullable
    private CombinedLoadStates lastPublicLoadStates;

    // 공개 평가 목록의 좋아요·댓글·공유·나중에 보기·더보기 클릭 리스너
    private final VideoDetailAdapter.OnReviewActionListener reviewActionListener =
            new VideoDetailAdapter.OnReviewActionListener() {
                @Override
                public void onLikeClick(@NonNull String ratingId, @NonNull Rating rating, long currentLikeCount) {
                    toggleReviewLike(ratingId, currentLikeCount);
                }

                @Override
                public void onCommentClick(@NonNull String ratingId,
                                           @NonNull Rating rating,
                                           @NonNull String authorName,
                                           @NonNull String authorMeta) {
                    Log.d(TAG, "댓글 바텀시트 열기: ratingId=" + ratingId);
                    CommentBottomSheetFragment sheet = CommentBottomSheetFragment.newInstance(
                            ratingId,
                            authorName,
                            authorMeta,
                            rating.getScore(),
                            rating.getComment());
                    sheet.show(getSupportFragmentManager(), "CommentBottomSheet");
                }

                @Override
                public void onShareClick(@NonNull Rating rating, @NonNull String authorName) {
                    String shareVideoId = rating.getVideoId() != null && !rating.getVideoId().isEmpty()
                            ? rating.getVideoId()
                            : videoId;
                    Log.d(TAG, "공유 바텀시트 열기: videoId=" + shareVideoId);
                    ShareRatingBottomSheetFragment sheet = ShareRatingBottomSheetFragment.newInstance(
                            authorName,
                            rating.getScore(),
                            rating.getComment(),
                            resolveCurrentVideoTitle(),
                            shareVideoId);
                    sheet.show(getSupportFragmentManager(), "ShareRatingBottomSheet");
                }

                @Override
                public void onWatchLaterClick(boolean alreadySaved) {
                    openWatchLaterBottomSheet(alreadySaved);
                }

                @Override
                public void onMoreClick(@NonNull View anchor,
                                        @NonNull String ratingId,
                                        @NonNull Rating rating,
                                        @NonNull String authorName) {
                    if (isFinishing() || isDestroyed() || rating.getUserId() == null) {
                        return;
                    }
                    String targetVideoId = rating.getVideoId() != null && !rating.getVideoId().isEmpty()
                            ? rating.getVideoId()
                            : videoId;
                    ModerationOptionsBottomSheetFragment sheet = ModerationOptionsBottomSheetFragment.forReview(
                            ratingId,
                            targetVideoId,
                            rating.getUserId());
                    sheet.show(getSupportFragmentManager(), "ModerationOptionsBottomSheet");
                }
            };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 작은 창으로 보던 다른 영상이 있으면 닫는다 (새 영상만 재생)
        VideoDetailActivity previous = pipActivity == null ? null : pipActivity.get();
        if (previous != null && previous != this && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && previous.isInPictureInPictureMode()) {
            previous.finishAndRemoveTask();
        }
        Log.d(TAG, "onCreate: savedState=" + (savedInstanceState != null)
                + ", launchedForResult=" + (getCallingActivity() != null));
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivityVideoDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        // 패널은 한 번 생성한다. 행이 화면 밖으로 나가도 입력과 기존 리스너를 유지한다.
        // 실제 부모는 DetailSectionViewHolder의 FrameLayout이다.
        // 아직 LayoutManager가 없는 RecyclerView를 inflate의 부모로 전달하지 않는다.
        headerBinding = ItemVideoDetailHeaderBinding.inflate(getLayoutInflater());
        statusBinding = ItemVideoDetailStatusBinding.inflate(getLayoutInflater());

        binding.videoBack.getRoot().setContentDescription(
                getString(R.string.video_detail_back_to_feed));
        binding.videoBack.getRoot().setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                //결과를 받으려고 이 화면을 연 원래 화면이 있으면, 현재 상세 화면을 닫는 코드.
                if (getCallingActivity() != null) {
                    Log.d(TAG, "상세 종료: finish, ratingChanged=" + ratingChanged);
                    // launcher로 연 경우 원래 화면의 결과 콜백으로 돌아간다.
                    finish();
                    return;
                }
                Intent intent = new Intent(VideoDetailActivity.this, MainActivity.class);
                // 기존 메인 위의 화면을 정리하고, 메인을 다시 열어 기본 피드 탭을 표시한다.
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
                finish();
            }
        });

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            if (fullscreenMode) {
                view.setPadding(0, 0, 0, 0);
                return insets;
            }
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });

        // 평가 탭에서 전달한 영상이 있으면 우선 사용한다.
        videoId = getIntent().getStringExtra(EXTRA_VIDEO_ID);
        categoryId = getIntent().getStringExtra(EXTRA_CATEGORY_ID);
        if (savedInstanceState != null) {
            categoryId = savedInstanceState.getString(STATE_CATEGORY_ID, categoryId);
            ratingChanged = savedInstanceState.getBoolean(STATE_RATING_CHANGED, false);
            restoredRatingDraft = savedInstanceState.getBundle(STATE_RATING_DRAFT);
            if (ratingChanged) {
                returnRatingChangeResult();
            }
        }
        // 디버그 화면을 직접 실행할 때만 '봤다고 가정한' 테스트 영상을 선택한다.
        // 실제 시청 기록이나 평가는 여기서 저장하지 않는다.
        if ((videoId == null || videoId.trim().isEmpty()) && BuildConfig.DEBUG) {
            videoId = "cUgYiPrtAA0";
            categoryId = null;
        }
        if (videoId == null || videoId.trim().isEmpty() || videoId.contains("/")) {
            makeToast(R.string.video_detail_missing_ids);
            finish();
            return;
        }
        videoId = videoId.trim();
        headerBinding.videoId.setText(getString(R.string.video_detail_video_id, videoId));
        headerBinding.ratingPanel.setCategoryId(categoryId);
        headerBinding.videoOpenYoutube.setOnClickListener(v -> YouTubeLinks.open(this, videoId));
        // Viewit 둘러보기: 플레이어를 아래로 끌어내리면 영상은 작은 창, 앱 메인으로 (장주원).
        // 2026-12-06 도엽과 협의해 "Viewit 둘러보기" 버튼은 없애고 끌어내리기로만 한다.
        // 롱폼만, 전체화면·작은 창일 때는 안 함. 작은 창을 못 띄우는 기기면 안내 없이 아무 일도 안 한다
        binding.videoPlayer.setOnSwipeDownListener(new VideoPlayerView.OnSwipeDownListener() {
            @Override
            public boolean canSwipeDown() {
                return !shortsVideo && !fullscreenMode && !isInPictureInPictureMode();
            }

            @Override
            public void onSwipeDown() {
                browseAppWithPip();
            }
        });
        // 앱 안 플레이어(4.2): 재생 시작 시 앱 시청 기록(5.1)을 users/{uid}/watchHistory/{videoId}에 기록한다.
        final WatchHistoryRepository watchHistoryRepository = new WatchHistoryRepository();
        binding.videoPlayer.setOnPlaybackStartedListener(new VideoPlayerView.OnPlaybackStartedListener() {
            @Override
            public void onPlaybackStarted(@NonNull String startedVideoId) {
                Log.d(TAG, "재생 시작 감지: 시청 기록 저장 요청, videoId=" + startedVideoId);
                watchHistoryRepository.recordWatch(startedVideoId);
            }
        });
        setupPlayerFullscreen();
        setupShortsNavigation();
        binding.videoPlayer.load(this, videoId, getIntent().getBooleanExtra(EXTRA_AUTOPLAY, false));
        // 가로 상태로 진입했을 때도 즉시 전체화면 레이아웃을 적용한다.
        applyFullscreenForOrientation(getResources().getConfiguration().orientation);
        loadVideoInfo();
        loadVideoExtras();
        RatingRepository repository = new RatingRepository();

        // 화면 진입 시 내 평가를 조회하도록 여기서 loadMyRating(); 호출.
        loadMyRating();
        // 화면의 Query/Adapter를 먼저 연결한 뒤 통계와 목록을 조회한다.
        setupPublicRatingsList();
        // 영상은 이 View 바깥에 있으므로 당겨도 고정되어 있다.
        binding.publicRatingSwipeRefresh.setOnChildScrollUpCallback(
                new SwipeRefreshLayout.OnChildScrollUpCallback() {
                    @Override
                    public boolean canChildScrollUp(@NonNull SwipeRefreshLayout parent, View child) {
                        return binding.publicRatingList.canScrollVertically(-1);
                    }
                });
        binding.publicRatingSwipeRefresh.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            @Override
            public void onRefresh() {
                refreshPublicRatingsFromUser();
            }
        });
        refreshPublicRatings();
        statusBinding.publicRatingRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (videoDetailAdapter != null) {
                    videoDetailAdapter.retry();
                }
            }
        });
        // 평가 패널의 '보관함에 담기' 버튼도 피드와 같은 나중에 보기 바텀시트를 연다.
        headerBinding.ratingPanel.setOnWatchLaterClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openWatchLaterBottomSheet(watchLaterSaved);
            }
        });
        // 패널 전체가 아니라 패널 안의 '평가 저장' 버튼에 리스너를 연결한다.
        headerBinding.ratingPanel.setOnSaveClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ratingWriteInProgress) {
                    return;
                }
                if (videoId == null || videoId.trim().isEmpty() || videoId.contains("/")
                        || categoryId == null || categoryId.trim().isEmpty()) {
                    Log.e(TAG, "평가 저장 중단: 영상 또는 카테고리 정보 없음");
                    makeToast(R.string.video_detail_missing_ids);
                    return;
                }

                // 현재 화면의 입력값으로 저장할 평가 객체를 만든다.
                Rating rating = new Rating();
                rating.setVideoId(videoId.trim());
                rating.setCategoryId(categoryId.trim());
                rating.setCriteria(headerBinding.ratingPanel.getCriteria());
                rating.setScore(headerBinding.ratingPanel.getScore());
                rating.setComment(headerBinding.ratingPanel.getComment());
                rating.setVisibility(headerBinding.ratingPanel.getRatingVisibility());

                // 작성자 UID는 Repository가 로그인 정보에서 채운다.
                // 같은 사용자·영상의 평가는 Repository가 기존 문서를 수정한다.
                ratingWriteInProgress = true;
                Log.d(TAG, "평가 저장 요청");
                repository.saveRating(rating)
                        .addOnSuccessListener(unused -> {
                            ratingWriteInProgress = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            Log.d(TAG, "평가 저장 성공");
                            ratingChanged = true;
                            returnRatingChangeResult();
                            // 서버 저장·수정 성공 후에만 공개 목록과 통계를 다시 읽는다.
                            refreshPublicRatings();
                            headerBinding.ratingPanel.setSaved(true);
                            headerBinding.myRatingDeleteArea.setVisibility(View.VISIBLE);

                            Toast.makeText(VideoDetailActivity.this,
                                    R.string.video_detail_save_success, LENGTH_SHORT).show();
                        })
                        .addOnFailureListener(error -> {
                            ratingWriteInProgress = false;
                            if (isFinishing() || isDestroyed()) {
                                return;
                            }
                            Log.e(TAG, "Rating save failed", error);
                            Toast.makeText(VideoDetailActivity.this,
                                    R.string.video_detail_save_error, Toast.LENGTH_LONG).show();
                        });
            }
        });
    }

    // 로그인한 사용자의 평가를 조회한다. 이 메서드는 문서를 저장하거나 수정하지 않는다.
    private void loadMyRating() {
        if (ratingWriteInProgress) {
            return;
        }
        myRatingLoaded = false;
        setupDeleteActions();
        headerBinding.myRatingDeleteArea.setVisibility(View.GONE);

        headerBinding.ratingPanel.setVisibility(View.GONE);
        headerBinding.myRatingStatus.setVisibility(View.VISIBLE);
        headerBinding.myRatingRetry.setVisibility(View.GONE);
        headerBinding.myRatingRetry.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                loadMyRating();
            }
        });

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        //유저가 없다면
        if (user == null) {
            headerBinding.myRatingStatus.setText(R.string.video_detail_rating_login_required);
            headerBinding.myRatingRetry.setVisibility(View.VISIBLE);
            return;
        }

        headerBinding.myRatingStatus.setText(R.string.video_detail_rating_loading);
        final String uid = user.getUid();
        RatingRepository repository = new RatingRepository();
        repository.getRating(uid, videoId)
                .addOnSuccessListener(new OnSuccessListener<DocumentSnapshot>() {
                    @Override
                    public void onSuccess(DocumentSnapshot snapshot) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
                        if (currentUser == null || !uid.equals(currentUser.getUid())) {
                            showMyRatingLoadError();
                            return;
                        }

                        try {
                            if (snapshot.exists()) {
                                // 평가 있음: 서버의 데이터를 입력 패널에 채운다.
                                Rating rating = snapshot.toObject(Rating.class);
                                if (rating == null || !Rating.isValidScore(rating.getScore())) {
                                    showMyRatingLoadError();
                                    return;
                                }
                                // 영상 정보 조회에 실패해도 저장된 평가의 카테고리를 사용할 수 있다.
                                if ((categoryId == null || categoryId.trim().isEmpty())
                                        && rating.getCategoryId() != null) {
                                    categoryId = rating.getCategoryId().trim();
                                    headerBinding.videoCategory.setText(getString(
                                            R.string.video_detail_category_id,
                                            CategoryNames.of(VideoDetailActivity.this, categoryId)));
                                    headerBinding.ratingPanel.setCategoryId(categoryId);
                                }
                                headerBinding.ratingPanel.setScoreAndCriteria(
                                        rating.getScore(), rating.getCriteria());
                                headerBinding.ratingPanel.setComment(rating.getComment());
                                headerBinding.ratingPanel.setRatingVisibility(rating.getVisibility());
                                headerBinding.ratingPanel.setSaved(true);
                                headerBinding.myRatingDeleteArea.setVisibility(View.VISIBLE);
                            } else {
                                // 평가 없음: 새로운 평가를 입력하는 상태로 만든다.
                                headerBinding.ratingPanel.setScore(0);
                                headerBinding.ratingPanel.setComment("");
                                headerBinding.ratingPanel.setRatingVisibility(Rating.VISIBILITY_PUBLIC);
                                headerBinding.ratingPanel.setSaved(false);
                            }

                            headerBinding.myRatingStatus.setVisibility(View.GONE);
                            headerBinding.myRatingRetry.setVisibility(View.GONE);
                            headerBinding.ratingPanel.setVisibility(View.VISIBLE);
                            myRatingLoaded = true;
                            // 서버 조회가 회전 전 입력값을 덮지 않도록 마지막에 복원한다.
                            restoreRatingDraft();
                        } catch (RuntimeException error) {
                            Log.e(TAG, "Rating data conversion failed", error);
                            showMyRatingLoadError();
                        }
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(Exception error) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        Log.e(TAG, "Rating load failed", error);
                        // 실패를 '평가 없음'으로 처리하지 않는다.
                        showMyRatingLoadError();
                    }
                });
    }

    private void showMyRatingLoadError() {
        headerBinding.myRatingDeleteArea.setVisibility(View.GONE);
        headerBinding.ratingPanel.setVisibility(View.GONE);
        headerBinding.myRatingStatus.setText(R.string.video_detail_rating_load_error);
        headerBinding.myRatingStatus.setVisibility(View.VISIBLE);
        headerBinding.myRatingRetry.setVisibility(View.VISIBLE);
    }

    private void setupDeleteActions() {
        headerBinding.myRatingShare.setOnClickListener(v -> shareMyRating());
        headerBinding.myRatingDelete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDeleteConfirmationDialog();
            }
        });
    }

    /**
     * Figma 06-D: 화면 가운데 뜨는 삭제 확인창.
     * MaterialAlertDialogBuilder가 별도의 창과 어두운 배경을 만들고,
     * ViewBinding으로 만든 XML이 제목·설명·버튼의 모양을 담당한다.
     * 이 메서드 자체는 서버 데이터를 지우지 않는다.
     */
    private void showDeleteConfirmationDialog() {
        if (ratingWriteInProgress || isFinishing() || isDestroyed()
                || (ratingDeleteDialog != null && ratingDeleteDialog.isShowing())) {
            return;
        }
        DialogRatingDeleteBinding dialogBinding =
                DialogRatingDeleteBinding.inflate(getLayoutInflater());
        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setView(dialogBinding.getRoot())
                .setBackground(ContextCompat.getDrawable(this, R.drawable.bg_rating_delete_dialog))
                // Builder 기본 여백 대신 Figma의 바깥 여백과 XML 내부 24dp 여백을 적용한다.
                .setBackgroundInsetStart(0)
                .setBackgroundInsetEnd(0)
                .setBackgroundInsetTop(0)
                .setBackgroundInsetBottom(0)
                .setCancelable(true)
                .create();
        ratingDeleteDialog = dialog;
        dialog.setCanceledOnTouchOutside(true);
        dialogBinding.ratingDeleteCancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 취소·바깥 터치·시스템 뒤로가기는 창만 닫는다.
                dialog.dismiss();
            }
        });
        dialogBinding.ratingDeleteConfirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ratingWriteInProgress) {
                    return;
                }
                dialog.dismiss();
                // 삭제 확인 버튼에서만 기존 Repository 삭제 로직으로 들어간다.
                // 성공/실패 처리와 성공 후 통계·목록 새로고침은 그대로 재사용한다.
                deleteMyRating();
            }
        });
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface ignored) {
                if (ratingDeleteDialog == dialog) {
                    ratingDeleteDialog = null;
                }
            }
        });
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setGravity(Gravity.CENTER);
            int margin = getResources().getDimensionPixelSize(R.dimen.space_xl);
            int availableWidth = binding.getRoot().getWidth() - margin * 2;
            int maxWidth = getResources().getDimensionPixelSize(
                    R.dimen.video_detail_delete_dialog_max_width);
            window.setLayout(Math.min(maxWidth, Math.max(1, availableWidth)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
            window.setDimAmount(0.32f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            window.setTitle(getString(R.string.video_detail_delete_dialog_title));
        }
    }

    private void deleteMyRating() {
        if (ratingWriteInProgress) {
            return;
        }
        ratingWriteInProgress = true;
        headerBinding.ratingPanel.setVisibility(View.GONE);
        headerBinding.myRatingDeleteArea.setVisibility(View.GONE);
        headerBinding.myRatingRetry.setVisibility(View.GONE);
        headerBinding.myRatingStatus.setText(R.string.video_detail_delete_loading);
        headerBinding.myRatingStatus.setVisibility(View.VISIBLE);

        Log.d(TAG, "평가 삭제 요청");
        new RatingRepository().deleteRating(videoId)
                .addOnSuccessListener(new OnSuccessListener<Void>() {
                    @Override
                    public void onSuccess(Void unused) {
                        ratingWriteInProgress = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        ratingChanged = true;
                        Log.d(TAG, "평가 삭제 성공");
                        returnRatingChangeResult();
                        headerBinding.ratingPanel.setScore(0);
                        headerBinding.ratingPanel.setComment("");
                        headerBinding.ratingPanel.setRatingVisibility(Rating.VISIBILITY_PUBLIC);
                        headerBinding.ratingPanel.setSaved(false);

                        headerBinding.myRatingStatus.setVisibility(View.GONE);
                        headerBinding.ratingPanel.setVisibility(View.VISIBLE);
                        // 삭제가 서버에 반영된 뒤에만 목록·통계를 새로 읽는다.
                        refreshPublicRatings();
                        makeToast(R.string.video_detail_delete_success);
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(Exception error) {
                        ratingWriteInProgress = false;
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        // 실패하면 입력값은 그대로 두고 다시 시도할 수 있게 한다.
                        Log.e(TAG, "Rating delete failed", error);

                        headerBinding.myRatingStatus.setVisibility(View.GONE);
                        headerBinding.ratingPanel.setVisibility(View.VISIBLE);
                        headerBinding.myRatingDeleteArea.setVisibility(View.VISIBLE);
                        makeToast(R.string.video_detail_delete_error);
                    }
                });
    }

    //화면 설정 → ViewHolder → Adapter.
    private void setupPublicRatingsList() {
        binding.publicRatingList.setLayoutManager(new LinearLayoutManager(this));
        RecyclerView.ItemAnimator animator = binding.publicRatingList.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }
        videoDetailAdapter = new VideoDetailAdapter(publicRatingOptions(), reviewActionListener);
        // ConcatAdapter는 순서만 연결하며, 평가의 조회·페이지 관리는 FirebaseUI가 담당한다.
        // 기본 viewType 분리로 정보용 Holder와 평가용 Holder가 섞이지 않는다.
        ConcatAdapter detailAdapter = new ConcatAdapter(
                new DetailSectionAdapter(headerBinding.getRoot()),
                videoDetailAdapter,
                new DetailSectionAdapter(statusBinding.getRoot()));
        binding.publicRatingList.setAdapter(detailAdapter);
        // 전체/팔로잉 칩: 목록의 조회 조건만 바꾸고, 평균·분포 통계는 전체 기준 그대로 둔다 (4.2 장주원)
        headerBinding.publicRatingFilterGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            applyRatingFilter(checkedIds.get(0) == R.id.public_rating_filter_following);
        });
        // FirebaseUI가 로딩·실패·빈 목록 상태를 전달한다. 실패 원인은 Logcat에도 남긴다.
        videoDetailAdapter.addLoadStateListener(states -> {
            renderPublicRatingsLoadState(states);
            return null;
        });

        // 댓글 바텀시트에서 댓글·답글을 등록하거나 삭제하면 해당 리뷰 행의 댓글 수를 즉시 반영한다.
        getSupportFragmentManager().setFragmentResultListener(
                CommentBottomSheetFragment.REQUEST_KEY,
                this,
                new FragmentResultListener() {
                    @Override
                    public void onFragmentResult(@NonNull String requestKey, @NonNull Bundle result) {
                        String ratingId = result.getString(CommentBottomSheetFragment.RESULT_RATING_ID, "");
                        boolean added = result.getBoolean(CommentBottomSheetFragment.RESULT_COMMENT_ADDED, false);
                        int delta = result.getInt(CommentBottomSheetFragment.RESULT_COMMENT_DELTA, added ? 1 : 0);
                        Log.d(TAG, "댓글 결과 수신(setFragmentResult): ratingId=" + ratingId + ", delta=" + delta);
                        if (delta != 0 && !ratingId.isEmpty() && videoDetailAdapter != null) {
                            videoDetailAdapter.adjustCommentCount(ratingId, delta);
                        }
                    }
                });

        // 더보기 바텀시트(ModerationOptionsBottomSheetFragment)에서 '관심 없음' 선택 결과를 수신한다 (5.5).
        getSupportFragmentManager().setFragmentResultListener(
                ModerationOptionsBottomSheetFragment.REQUEST_KEY,
                this,
                new FragmentResultListener() {
                    @Override
                    public void onFragmentResult(@NonNull String requestKey, @NonNull Bundle result) {
                        String action = result.getString(ModerationOptionsBottomSheetFragment.RESULT_ACTION, "");
                        String hiddenRatingId = result.getString(ModerationOptionsBottomSheetFragment.RESULT_RATING_ID, "");
                        if (!ModerationOptionsBottomSheetFragment.ACTION_NOT_INTERESTED.equals(action)
                                || hiddenRatingId.isEmpty()
                                || isFinishing() || isDestroyed() || videoDetailAdapter == null) {
                            return;
                        }
                        videoDetailAdapter.addHiddenRatingId(hiddenRatingId);
                        recheckPublicRatingsEmptyState();
                        if (binding != null) {
                            Snackbar.make(binding.getRoot(), R.string.moderation_review_hidden,
                                            Snackbar.LENGTH_LONG)
                                    .setAction(R.string.moderation_undo, v -> {
                                        moderationRepository.unhideRating(hiddenRatingId);
                                        if (!isFinishing() && !isDestroyed() && videoDetailAdapter != null) {
                                            videoDetailAdapter.removeHiddenRatingId(hiddenRatingId);
                                            recheckPublicRatingsEmptyState();
                                        }
                                    })
                                    .show();
                        }
                    }
                });

        // 공유 바텀시트(ShareRatingBottomSheetFragment)에서 setFragmentResult()로 전달한 결과를 수신한다.
        getSupportFragmentManager().setFragmentResultListener(
                ShareRatingBottomSheetFragment.REQUEST_KEY,
                this,
                new FragmentResultListener() {
                    @Override
                    public void onFragmentResult(@NonNull String requestKey, @NonNull Bundle result) {
                        String action = result.getString(ShareRatingBottomSheetFragment.RESULT_ACTION, "");
                        Log.d(TAG, "공유 결과 수신(setFragmentResult): action=" + action);
                        if (ShareRatingBottomSheetFragment.ACTION_COPY_LINK.equals(action)) {
                            makeToast(R.string.share_copied_toast);
                        } else if (ShareRatingBottomSheetFragment.ACTION_KAKAOTALK.equals(action)) {
                            makeToast(R.string.share_kakaotalk_opened_toast);
                        } else if (ShareRatingBottomSheetFragment.ACTION_SMS.equals(action)) {
                            makeToast(R.string.share_sms_opened_toast);
                        } else if (ShareRatingBottomSheetFragment.ACTION_MORE.equals(action)) {
                            makeToast(R.string.share_more_opened_toast);
                        }
                    }
                });

        // 나중에 보기 바텀시트(WatchLaterBottomSheetFragment)에서 저장·취소 결과를 수신해 북마크 아이콘을 갱신한다.
        getSupportFragmentManager().setFragmentResultListener(
                WatchLaterBottomSheetFragment.REQUEST_KEY,
                this,
                new FragmentResultListener() {
                    @Override
                    public void onFragmentResult(@NonNull String requestKey, @NonNull Bundle result) {
                        String resultVideoId = result.getString(WatchLaterBottomSheetFragment.RESULT_VIDEO_ID, "");
                        boolean saved = result.getBoolean(WatchLaterBottomSheetFragment.RESULT_SAVED, false);
                        Log.d(TAG, "나중에 보기 결과 수신(setFragmentResult): videoId="
                                + resultVideoId + ", saved=" + saved);
                        if (videoId != null && videoId.equals(resultVideoId)) {
                            watchLaterSaved = saved;
                            if (videoDetailAdapter != null) {
                                videoDetailAdapter.setWatchLaterSaved(saved);
                            }
                        }
                    }
                });
    }

    private String resolveCurrentVideoTitle() {
        if (loadedVideo != null && loadedVideo.getTitle() != null) {
            return loadedVideo.getTitle();
        }
        return headerBinding.videoTitle.getText().toString();
    }

    // 상단 '보관함에 담기' 버튼과 공개 평가 카드 '나중에 보기' 버튼이 같은 바텀시트를 공유한다.
    private void openWatchLaterBottomSheet(boolean initialSaved) {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) {
            makeToast(R.string.reactions_login_required);
            return;
        }
        String title = resolveCurrentVideoTitle();
        String meta = "";
        String thumbUrl = "";
        if (loadedVideo != null) {
            String duration = DurationFormat.format(loadedVideo.getDurationSeconds());
            String channel = loadedVideo.getChannelTitle();
            meta = channel == null || channel.isEmpty()
                    ? duration
                    : getString(R.string.video_meta, channel, duration);
            thumbUrl = loadedVideo.getThumbnailUrl() != null ? loadedVideo.getThumbnailUrl() : "";
        }
        Log.d(TAG, "영상 상세 나중에 보기 바텀시트 열기: videoId=" + videoId + ", saved=" + initialSaved);
        WatchLaterBottomSheetFragment sheet = WatchLaterBottomSheetFragment.newInstance(
                videoId, title, meta, thumbUrl, initialSaved);
        sheet.show(getSupportFragmentManager(), "WatchLaterBottomSheet");
    }

    // 현재 로그인 사용자가 이 영상을 보관함에 담았는지 조회해 공개 평가 카드의 북마크 아이콘에 반영한다.
    private void loadWatchLaterStatus() {
        if (videoId == null || videoId.isEmpty()
                || FirebaseAuth.getInstance().getCurrentUser() == null) {
            watchLaterSaved = false;
            if (videoDetailAdapter != null) {
                videoDetailAdapter.setWatchLaterSaved(false);
            }
            return;
        }
        watchLaterRepository.isSaved(videoId)
                .addOnSuccessListener(new OnSuccessListener<Boolean>() {
                    @Override
                    public void onSuccess(Boolean saved) {
                        if (isFinishing() || isDestroyed()) {
                            return;
                        }
                        watchLaterSaved = Boolean.TRUE.equals(saved);
                        if (videoDetailAdapter != null) {
                            videoDetailAdapter.setWatchLaterSaved(watchLaterSaved);
                        }
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(@NonNull Exception error) {
                        Log.w(TAG, "나중에 보기 상태 조회 실패: videoId=" + videoId, error);
                    }
                });
    }

    // 공개 평가 카드의 좋아요 토글: ratings/{ratingId}/likes/{uid} 와 likeCount ±1을 한 번에 반영한다.
    private void toggleReviewLike(@NonNull final String ratingId, final long currentLikeCount) {
        if (ratingId.isEmpty() || ratingId.contains("/")) {
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            makeToast(R.string.reactions_login_required);
            return;
        }
        if (!likeRequestsInFlight.add(ratingId)) {
            return;
        }

        final String uid = user.getUid();
        final DocumentReference ratingRef = db.collection(FirestorePaths.RATINGS).document(ratingId);
        final DocumentReference likeRef = ratingRef.collection(FirestorePaths.LIKES).document(uid);

        likeRef.get()
                .addOnSuccessListener(new OnSuccessListener<DocumentSnapshot>() {
                    @Override
                    public void onSuccess(DocumentSnapshot snapshot) {
                        final boolean currentlyLiked = snapshot.exists();
                        WriteBatch batch = db.batch();
                        if (currentlyLiked) {
                            batch.delete(likeRef);
                            batch.update(ratingRef, "likeCount", FieldValue.increment(-1));
                        } else {
                            Map<String, Object> data = new HashMap<>();
                            data.put("createdAt", FieldValue.serverTimestamp());
                            data.put("userId", uid);   // 내 활동(6.3)에서 내가 좋아요한 평가를 찾을 때 쓴다
                            batch.set(likeRef, data);
                            batch.update(ratingRef, "likeCount", FieldValue.increment(1));
                        }
                        batch.commit()
                                .addOnSuccessListener(new OnSuccessListener<Void>() {
                                    @Override
                                    public void onSuccess(Void unused) {
                                        likeRequestsInFlight.remove(ratingId);
                                        if (isFinishing() || isDestroyed() || videoDetailAdapter == null) {
                                            return;
                                        }
                                        boolean nextLiked = !currentlyLiked;
                                        long nextCount = nextLiked
                                                ? currentLikeCount + 1L
                                                : Math.max(0L, currentLikeCount - 1L);
                                        videoDetailAdapter.updateLikeState(ratingId, nextLiked, nextCount);
                                        Log.d(TAG, "리뷰 좋아요 토글 성공: ratingId=" + ratingId
                                                + ", liked=" + nextLiked + ", count=" + nextCount);
                                    }
                                })
                                .addOnFailureListener(new OnFailureListener() {
                                    @Override
                                    public void onFailure(@NonNull Exception error) {
                                        likeRequestsInFlight.remove(ratingId);
                                        Log.e(TAG, "리뷰 좋아요 저장 실패: ratingId=" + ratingId, error);
                                        if (!isFinishing() && !isDestroyed()) {
                                            makeToast(R.string.reactions_save_error);
                                        }
                                    }
                                });
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(@NonNull Exception error) {
                        likeRequestsInFlight.remove(ratingId);
                        Log.e(TAG, "리뷰 좋아요 상태 조회 실패: ratingId=" + ratingId, error);
                        if (!isFinishing() && !isDestroyed()) {
                            makeToast(R.string.reactions_save_error);
                        }
                    }
                });
    }

    // ---------- 평가 목록 전체/팔로잉 필터 (4.2 장주원) ----------

    private void applyRatingFilter(boolean following) {
        if (following == followingOnly || videoDetailAdapter == null) {
            return;
        }
        followingOnly = following;
        headerBinding.publicRatingHeading.setText(following
                ? R.string.video_detail_following_heading : R.string.video_detail_public_heading);
        // 제목 옆 숫자는 전체 공개 평가 수라 팔로잉에서는 숨긴다
        headerBinding.publicRatingCount.setVisibility(following ? View.GONE : View.VISIBLE);
        if (!following) {
            videoDetailAdapter.clearProfiles();
            videoDetailAdapter.updateOptions(publicRatingOptions());
            return;
        }
        if (followingIds != null) {
            showFollowingRatings();
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            followingIds = new ArrayList<>();
            showFollowingRatings();
            return;
        }
        statusBinding.publicRatingListLoading.setVisibility(View.VISIBLE);
        followingRatingsQuery.loadFollowingIds(user.getUid(), new FollowingRatingsQuery.Callback<List<String>>() {
            @Override
            public void onSuccess(List<String> result) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                followingIds = result;
                if (followingOnly) {
                    showFollowingRatings();
                }
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                Log.e(TAG, "Following list load failed", error);
                statusBinding.publicRatingListLoading.setVisibility(View.GONE);
                makeToast(R.string.video_detail_public_list_error);
                headerBinding.publicRatingFilterGroup.check(R.id.public_rating_filter_all);
            }
        });
    }

    private void showFollowingRatings() {
        videoDetailAdapter.clearProfiles();
        videoDetailAdapter.updateOptions(new FirestorePagingOptions.Builder<Rating>()
                .setLifecycleOwner(this)
                .setQuery(followingRatingsQuery.query(videoId, followingIds),
                        new PagingConfig(10, 5, false), Rating.class)
                .build());
    }

    // FirebaseUI가 사용할 조회 설정만 준비한다. 생명주기에 맞춘 시작·정지는 FirebaseUI가 관리한다.
    // setLifecycleOwner(this)는 Activity 생명주기와 연결하며 실시간 데이터 구독을 뜻하지 않는다.
    private FirestorePagingOptions<Rating> publicRatingOptions() {
        return new FirestorePagingOptions.Builder<Rating>()
                .setLifecycleOwner(this)
                .setQuery(new RatingRepository().publicVideoRatingsQuery(videoId)
                                .orderBy("score").orderBy(FieldPath.documentId()),
                        new PagingConfig(10, 5, false), Rating.class)
                .build();
    }

    /**
     * 통계와 목록을 다시 읽는 공통 진입점이다.
     * 화면 진입/새로고침/저장·수정·삭제 성공 리스너에서 호출한다.
     * 내 평가 입력 패널을 다시 읽지 않으므로 작성 중인 별점과 한줄평을 덮어쓰지 않는다.
     */
    // 목록 맨 위에서 당길 때 호출한다. 손가락을 여러 번 움직여도 중복 조회하지 않는다.
    private void refreshPublicRatingsFromUser() {
        if (ratingWriteInProgress || publicStatisticsLoading || publicListRefreshing) {
            updatePublicRefreshIndicator();
            return;
        }
        refreshPublicRatings();
    }

    // 다음 페이지 append 로딩은 새로고침과 별개이므로 위쪽 당기기 표시에는 포함하지 않는다.
    private void updatePublicRefreshIndicator() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        boolean refreshing = publicStatisticsLoading || publicListRefreshing;
        binding.publicRatingSwipeRefresh.setRefreshing(refreshing);
    }

    private void refreshPublicRatings() {
        if (videoId == null || ratingWriteInProgress) {
            return;
        }
        final int request = ++publicStatisticsRequest;
        publicStatisticsLoading = true;
        publicListRefreshing = videoDetailAdapter != null;
        updatePublicRefreshIndicator();
        headerBinding.publicRatingLoading.setVisibility(View.VISIBLE);
        headerBinding.publicRatingStatistics.setVisibility(View.GONE);
        headerBinding.publicRatingStatus.setText(R.string.video_detail_public_loading);
        headerBinding.publicRatingStatus.setVisibility(View.VISIBLE);

        if (videoDetailAdapter != null) {
            videoDetailAdapter.clearProfiles();
            videoDetailAdapter.refresh();
        }
        refreshModerationFilters();
        loadWatchLaterStatus();
        // 목록과 별도로 전체 공개 평가 통계를 조회한다.
        new RatingRepository().loadPublicVideoStatistics(videoId,
                // 통계 조회 성공: 목록 페이지가 아닌 전체 공개 평가를 기준으로 표시한다.
                new OnSuccessListener<Video>() {
                    @Override
                    public void onSuccess(Video statistics) {
                        if (isFinishing() || isDestroyed() || request != publicStatisticsRequest) {
                            return;
                        }
                        Log.d(TAG, "Public statistics loaded: count="
                                + statistics.getPublicRatingCount() + ", average=" + statistics.getRatingAverage());
                        publicStatisticsLoading = false;
                        updatePublicRefreshIndicator();
                        headerBinding.publicRatingLoading.setVisibility(View.GONE);
                        headerBinding.publicRatingCount.setText(getString(
                                R.string.video_detail_public_count, statistics.getPublicRatingCount()));
                        headerBinding.publicRatingStatistics.setStats(statistics);
                        headerBinding.publicRatingStatistics.setVisibility(View.VISIBLE);
                        if (statistics.getPublicRatingCount() == 0) {
                            headerBinding.publicRatingStatus.setText(R.string.video_detail_public_empty);
                        } else {
                            headerBinding.publicRatingStatus.setVisibility(View.GONE);
                        }
                    }
                },
                // 통계 조회 실패 시
                new OnFailureListener() {
                    @Override
                    public void onFailure(Exception error) {
                        if (isFinishing() || isDestroyed() || request != publicStatisticsRequest) {
                            return;
                        }
                        Log.e(TAG, "Public statistics load failed", error);
                        publicStatisticsLoading = false;
                        updatePublicRefreshIndicator();
                        headerBinding.publicRatingLoading.setVisibility(View.GONE);
                        headerBinding.publicRatingStatus.setText(R.string.video_detail_public_error);
                        headerBinding.publicRatingStatus.setVisibility(View.VISIBLE);
                        // 실패를 통계 0개로 바꾸지 않는다. 새로고침으로 다시 조회할 수 있다.
                    }
                });
    }

    // 목록 오류와 집계 오류는 독립적으로 표시한다. 통계 성공이 목록 성공을 의미하지는 않는다.
    private void renderPublicRatingsLoadState(CombinedLoadStates states) {
        lastPublicLoadStates = states;
        if (videoDetailAdapter == null || isDestroyed()) {
            return;
        }
        LoadState refresh = states.getRefresh();
        LoadState append = states.getAppend();
        // 성공·빈 목록·오류는 모두 NotLoading/Error로 종료되어 로딩 표시가 남지 않는다.
        publicListRefreshing = refresh instanceof LoadState.Loading;
        updatePublicRefreshIndicator();
        boolean loading = refresh instanceof LoadState.Loading || append instanceof LoadState.Loading;
        statusBinding.publicRatingListLoading.setVisibility(loading ? View.VISIBLE : View.GONE);
        statusBinding.publicRatingRetry.setVisibility(
                refresh instanceof LoadState.Error || append instanceof LoadState.Error ? View.VISIBLE : View.GONE);
        if (refresh instanceof LoadState.Error || append instanceof LoadState.Error) {
            LoadState.Error failure = refresh instanceof LoadState.Error
                    ? (LoadState.Error) refresh : (LoadState.Error) append;
            Log.e(TAG, "Public rating list load failed", failure.getError());
            statusBinding.publicRatingListStatus.setText(R.string.video_detail_public_list_error);
            statusBinding.publicRatingListStatus.setVisibility(View.VISIBLE);
        } else if (refresh instanceof LoadState.NotLoading
                && videoDetailAdapter.getVisibleItemCount() == 0) {
            statusBinding.publicRatingListStatus.setText(!followingOnly ? R.string.video_detail_public_empty
                    : (followingIds != null && followingIds.isEmpty()
                    ? R.string.video_detail_following_none : R.string.video_detail_following_empty));
            statusBinding.publicRatingListStatus.setVisibility(View.VISIBLE);
        } else {
            if (refresh instanceof LoadState.NotLoading) {
                Log.d(TAG, "Public rating list loaded: rows=" + videoDetailAdapter.getVisibleItemCount());
            }
            statusBinding.publicRatingListStatus.setVisibility(View.GONE);
        }
    }

    // 차단 사용자(6.3)와 숨긴 리뷰(5.5) 필터를 최신 상태로 반영한다.
    private void refreshModerationFilters() {
        moderationRepository.loadFilterSnapshot().addOnSuccessListener(snapshot -> {
            if (isFinishing() || isDestroyed() || videoDetailAdapter == null) {
                return;
            }
            videoDetailAdapter.updateFilterSets(snapshot.blockedUserIds, snapshot.hiddenRatingIds);
            recheckPublicRatingsEmptyState();
        });
    }

    private void recheckPublicRatingsEmptyState() {
        if (lastPublicLoadStates != null) {
            renderPublicRatingsLoadState(lastPublicLoadStates);
        }
    }

    // 영상 정보는 VideoRepository로 받는다: Firestore 저장본이 30일 안이면 그대로, 아니면 YouTube에서 받아 저장(4.1).
    // 결과는 메인 스레드로 오므로 따로 스레드를 만들지 않는다.
    private void loadVideoInfo() {
        new VideoRepository().getVideo(videoId, new VideoRepository.Callback<Video>() {
            @Override
            public void onSuccess(Video video) {
                if (isDestroyed()) {
                    return;
                }
                loadedVideo = video;
                categoryId = video.getCategoryId();
                headerBinding.videoTitle.setText(video.getTitle());
                headerBinding.videoChannel.setText(video.getChannelTitle());
                headerBinding.videoCategory.setText(getString(
                        R.string.video_detail_category_id, CategoryNames.of(VideoDetailActivity.this, categoryId)));
                loadChannelInfo(video.getChannelId());
                resolveShorts(video);
                headerBinding.ratingPanel.setCategoryId(categoryId);
                binding.videoPlayer.setThumbnailUrl(video.getThumbnailUrl());
            }

            @Override
            public void onError(@NonNull Exception error) {
                // 오류 안내에는 API 키가 들어 있지 않다. 이유별 문구(키 없음·사용량·인터넷 등)를 보여 준다.
                if (!isDestroyed()) {
                    Log.e(TAG, "영상 정보 조회 실패: " + error.getClass().getSimpleName());
                    headerBinding.videoTitle.setText(
                            YouTubeErrorMessage.of(VideoDetailActivity.this, error));
                }
            }
        });
    }

    // 채널 사진·구독자 수 (1유닛, 앱이 켜져 있는 동안 메모리에 둠). 못 받으면 기본 사진·이름만
    private void loadChannelInfo(@Nullable String channelId) {
        if (channelId == null || channelId.isEmpty()) {
            return;
        }
        YouTubeApi.getInstance().fetchChannel(channelId, new YouTubeApi.Callback<ChannelInfo>() {
            @Override
            public void onSuccess(ChannelInfo info) {
                if (isDestroyed()) {
                    return;
                }
                Glide.with(VideoDetailActivity.this)
                        .load(info.thumbnailUrl)
                        .placeholder(R.drawable.avatar_default)
                        .error(R.drawable.avatar_default)
                        .circleCrop()
                        .into(headerBinding.videoChannelAvatar);
                subscribersText = info.subscriberCount == ChannelInfo.HIDDEN ? ""
                        : getString(R.string.video_detail_subscribers,
                            ViewCountFormat.format(VideoDetailActivity.this, info.subscriberCount));
                renderChannelMeta();
            }

            @Override
            public void onError(YouTubeException error) {
                Log.w(TAG, "채널 정보 조회 실패: " + error.getReason());
            }
        });
    }

    // 내 평가 공유하기: 저장된 내 평가(별점·한줄평)를 공유 바텀시트로
    private void shareMyRating() {
        double score = headerBinding.ratingPanel.getScore();
        if (!Rating.isValidScore(score)) {
            return;
        }
        com.google.firebase.auth.FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        String name = user != null && user.getDisplayName() != null ? user.getDisplayName() : "";
        ShareRatingBottomSheetFragment sheet = ShareRatingBottomSheetFragment.newInstance(
                name, score, headerBinding.ratingPanel.getComment(), resolveCurrentVideoTitle(), videoId);
        sheet.show(getSupportFragmentManager(), "ShareRatingBottomSheet");
    }

    // ---------- 화면 속 화면 (다른 앱 위에 작게 띄우기) ----------
    // 재생 중에 홈 버튼 등으로 나가면 영상만 작은 창으로 다른 앱 위에 계속 보인다 (권한 필요 없음, Android 8+).
    // 영상이 계속 보이는 상태라 YouTube 정책(안 보이는 백그라운드 재생 금지)에도 맞는다.
    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (binding != null && binding.videoPlayer.isPlaying()) {
            enterPip();
        }
    }

    // 작은 창으로 바꾼다. 쇼츠는 세로(9:16), 나머지는 16:9. 못 하면 false
    private boolean enterPip() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || isInPictureInPictureMode()) {
            return false;
        }
        try {
            boolean ok = enterPictureInPictureMode(new PictureInPictureParams.Builder()
                    .setAspectRatio(shortsVideo ? new Rational(9, 16) : new Rational(16, 9))
                    .build());
            if (ok) pipActivity = new java.lang.ref.WeakReference<>(this);
            return ok;
        } catch (IllegalStateException e) {
            Log.w(TAG, "화면 속 화면 실패", e);   // 기기 설정에서 꺼 둔 경우
            return false;
        }
    }

    // 작은 창이 된 뒤 앱 메인을 앞으로 가져온다 (장주원, 2026-12-06 수정).
    // 피드 등에서 들어오면 메인과 이 화면이 같은 작업(task)에 있다가, 작은 창이 되면서 이 화면만 새 작업으로 옮겨진다.
    // 이때 startActivity(NEW_TASK)로 메인을 열면 같은 앱의 작업인 작은 창 쪽에 메인이 새로 쌓여
    // 영상 대신 피드가 작은 창에 보였다. 그래서 메인이 맨 아래에 있는 원래 작업을 찾아 그 작업을 앞으로 가져온다.
    // 메인 작업이 없으면(다른 앱에서 공유로 바로 들어온 경우 등) 새 작업에 메인을 연다.
    private void bringMainToFront() {
        ActivityManager activityManager = getSystemService(ActivityManager.class);
        if (activityManager != null) {
            for (ActivityManager.AppTask task : activityManager.getAppTasks()) {
                try {
                    ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                    int id = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? info.taskId : info.id;
                    if (id != getTaskId() && info.baseActivity != null
                            && MainActivity.class.getName().equals(info.baseActivity.getClassName())) {
                        task.moveToFront();
                        return;
                    }
                } catch (IllegalArgumentException e) {
                    Log.w(TAG, "앱 작업 정보를 읽지 못함", e);   // 그 사이 작업이 사라진 경우
                }
            }
        }
        Intent main = new Intent(this, MainActivity.class);
        main.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
        startActivity(main);
    }

    // "Viewit 둘러보기": 영상을 작은 창으로 띄우고 앱 메인으로 간다 (작은 창을 누르면 다시 이 화면).
    // 플레이어를 아래로 끌어내릴 때 부른다. 작은 창을 못 띄우면 아무 일도 안 한다
    private void browseAppWithPip() {
        browseAfterPip = true;
        if (!enterPip()) {
            browseAfterPip = false;
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean inPip, @NonNull Configuration newConfig) {
        super.onPictureInPictureModeChanged(inPip, newConfig);
        if (binding == null) {
            return;
        }
        // 작은 창에서는 영상만 보이게 (앱바·평가 목록 숨김). 돌아오면 원래대로
        if (inPip && browseAfterPip) {
            browseAfterPip = false;
            bringMainToFront();
        }
        if (!inPip && getLifecycle().getCurrentState() == androidx.lifecycle.Lifecycle.State.CREATED) {
            // 작은 창을 X로 닫음 → 이 화면도 끝낸다 (빈 화면이 최근 앱에 남지 않게)
            finishAndRemoveTask();
            return;
        }
        if (inPip) {
            binding.videoAppBar.setVisibility(View.GONE);
            binding.videoDivider.setVisibility(View.GONE);
            binding.publicRatingSwipeRefresh.setVisibility(View.GONE);
            ViewGroup.LayoutParams params = binding.videoPlayer.getLayoutParams();
            params.height = ViewGroup.LayoutParams.MATCH_PARENT;
            binding.videoPlayer.setLayoutParams(params);
            binding.videoPlayer.setFullscreen(true);
            updateShortsNavigation();   // 작은 창에서는 ‹ › 숨김
        } else {
            applyFullscreenForOrientation(getResources().getConfiguration().orientation);
        }
    }

    // 조회수·#해시태그는 계속 바뀌어서 Firestore에 두지 않고 YouTube에서 바로 받는다(1유닛, 앱이 켜져 있는 동안 메모리에 둠).
    private void loadVideoExtras() {
        YouTubeApi.getInstance().fetchVideoExtras(videoId, new YouTubeApi.Callback<VideoExtras>() {
            @Override
            public void onSuccess(VideoExtras extras) {
                if (!isDestroyed()) {
                    showVideoExtras(buildExtrasLine(extras));
                }
            }

            @Override
            public void onError(YouTubeException error) {
                Log.w(TAG, "조회수·해시태그 조회 실패: " + error.getReason());
                if (!isDestroyed()) {
                    showVideoExtras("");
                }
            }
        });
    }

    // 조회수는 채널 카드("구독자 · 조회수")로, 해시태그만 돌려준다 (없으면 "")
    private String buildExtrasLine(VideoExtras extras) {
        viewsText = extras.getViewCount() == VideoExtras.UNKNOWN ? ""
                : getString(R.string.video_detail_views, ViewCountFormat.format(this, extras.getViewCount()));
        renderChannelMeta();
        return TextUtils.join(" ", extras.getHashtags());
    }

    // 채널 카드 둘째 줄: "구독자 123만명 · 조회수 45만회" (있는 것만)
    private void renderChannelMeta() {
        String line;
        if (subscribersText.isEmpty()) line = viewsText;
        else if (viewsText.isEmpty()) line = subscribersText;
        else line = getString(R.string.video_detail_channel_meta, subscribersText, viewsText);
        headerBinding.videoChannelSubscribers.setText(line);
        headerBinding.videoChannelSubscribers.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ---------- 쇼츠(세로 영상) ----------

    // 세로 영상이면 플레이어를 세로로 길게, 전체화면도 세로로, 작은 창도 세로 비율로
    private void applyShorts(@Nullable Boolean vertical) {
        if (vertical == null || binding == null) return;
        shortsVideo = vertical;
        applyFullscreenForOrientation(getResources().getConfiguration().orientation);
    }

    // 저장본에 세로 여부가 없으면 YouTube에서 한 번 받는다 (1유닛)
    private void resolveShorts(Video video) {
        if (video.getVertical() != null) {
            applyShorts(video.getVertical());
            return;
        }
        YouTubeApi.getInstance().fetchVideo(videoId, new YouTubeApi.Callback<Video>() {
            @Override
            public void onSuccess(Video fresh) {
                if (!isDestroyed()) applyShorts(fresh.getVertical());
            }

            @Override
            public void onError(YouTubeException error) {
                // 모르면 가로로 둔다
            }
        });
    }

    // 세로 영상 플레이어 높이: 화면 너비의 16/9, 단 화면 높이의 45%까지 (아래 평가·댓글이 넉넉히 보이게)
    private int shortsPlayerHeight() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.min(Math.round(m.widthPixels * 16f / 9f), Math.round(m.heightPixels * 0.45f));
    }

    // ---------- 전/다음·자동 재생 (쇼츠·롱폼) ----------

    private void setupShortsNavigation() {
        ArrayList<String> queue = getIntent().getStringArrayListExtra(EXTRA_PLAY_QUEUE);
        int index = queue == null ? -1 : queue.indexOf(videoId);
        if (index >= 0) {
            playQueue = queue;
            playIndex = index;
        }
        binding.videoShortsPrevious.setOnClickListener(v -> openQueued(playIndex - 1, false));
        binding.videoShortsNext.setOnClickListener(v -> openQueued(playIndex + 1, false));
        binding.videoShortsAutoplay.setChecked(shortsAutoplayPrefs().getBoolean(PREF_SHORTS_AUTOPLAY, false));
        binding.videoShortsAutoplay.setOnCheckedChangeListener((button, checked) ->
                shortsAutoplayPrefs().edit().putBoolean(PREF_SHORTS_AUTOPLAY, checked).apply());
        // 영상이 끝나면, 자동 재생이 켜져 있고 화면을 보고 있을 때만 다음 영상으로 (작은 창에서는 그대로 멈춤)
        binding.videoPlayer.setOnPlaybackEndedListener(() -> {
            if (binding.videoShortsAutoplay.isChecked() && hasQueued(playIndex + 1)
                    && !isInPictureInPictureMode()
                    && getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
                openQueued(playIndex + 1, true);
            }
        });
    }

    private SharedPreferences shortsAutoplayPrefs() {
        return getSharedPreferences(PREFS_PLAYER, MODE_PRIVATE);
    }

    private boolean hasQueued(int index) {
        return playQueue != null && index >= 0 && index < playQueue.size();
    }

    // 같은 목록을 들고 그 영상의 상세를 새로 연다. 지금 화면은 닫아서 뒤로 가기는 원래 목록으로
    private void openQueued(int index, boolean autoplay) {
        if (!hasQueued(index)) return;
        binding.videoPlayer.saveWatchPosition();
        Intent next = new Intent(this, VideoDetailActivity.class);
        next.putExtra(EXTRA_VIDEO_ID, playQueue.get(index));
        next.putStringArrayListExtra(EXTRA_PLAY_QUEUE, playQueue);
        next.putExtra(EXTRA_AUTOPLAY, autoplay);
        startActivity(next);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    // 목록이 있고 전체화면·작은 창이 아닐 때만 보인다.
    // - 자동 재생 스위치: 다음 영상이 있으면 (쇼츠·롱폼 모두)
    // - ‹ › 버튼: 세로 플레이어일 때만 (양옆 검은 여백 위에 올림. 가로 영상은 화면을 가려서 안 띄움)
    private void updateShortsNavigation() {
        boolean show = playQueue != null && !fullscreenMode && !isInPictureInPictureMode();
        boolean arrows = show && shortsVideo;
        binding.videoShortsPrevious.setVisibility(arrows && hasQueued(playIndex - 1) ? View.VISIBLE : View.GONE);
        binding.videoShortsNext.setVisibility(arrows && hasQueued(playIndex + 1) ? View.VISIBLE : View.GONE);
        binding.videoShortsAutoplay.setVisibility(show && hasQueued(playIndex + 1) ? View.VISIBLE : View.GONE);
    }

    // 조회수·해시태그 한 줄 보여 주기 (빈 문자열이면 숨김)
    private void showVideoExtras(String line) {
        if(line.isEmpty())
            headerBinding.videoStats.setVisibility(View.GONE);
        else {
            headerBinding.videoStats.setText(line);
            headerBinding.videoStats.setVisibility(View.VISIBLE);
        }
    }

    // setResult()는 결과를 준비하고, 종료될 때 원래 화면에 전달한다.
    private void returnRatingChangeResult() {
        Intent result = new Intent();
        result.putExtra(EXTRA_VIDEO_ID, videoId);
        result.putExtra(EXTRA_RATING_CHANGED, true);
        setResult(RESULT_OK, result);
        Log.d(TAG, "결과 준비: setResult(RESULT_OK), ratingChanged=true");
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        outState.putBoolean(STATE_RATING_CHANGED, ratingChanged);
        outState.putString(STATE_CATEGORY_ID, categoryId);
        if (restoredRatingDraft != null) {
            outState.putBundle(STATE_RATING_DRAFT, restoredRatingDraft);
        } else if (myRatingLoaded && !ratingWriteInProgress) {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null) {
                Bundle draft = new Bundle();
                draft.putString("userId", user.getUid());
                draft.putDoubleArray("criteria", headerBinding.ratingPanel.getCriteriaValues());
                draft.putString("comment", headerBinding.ratingPanel.getComment());
                draft.putString("visibility", headerBinding.ratingPanel.getRatingVisibility());
                outState.putBundle(STATE_RATING_DRAFT, draft);
            }
        }
        super.onSaveInstanceState(outState);
        Log.d(TAG, "onSaveInstanceState: 평가 입력 상태 저장");
    }

    @Override
    protected void onRestoreInstanceState(@NonNull Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        // 조회 중이면 조회 성공 콜백에서 복원한다.
        restoreRatingDraft();
        Log.d(TAG, "onRestoreInstanceState: 복원 요청, ratingLoaded=" + myRatingLoaded);
    }

    private void restoreRatingDraft() {
        if (!myRatingLoaded || restoredRatingDraft == null) {
            return;
        }
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user != null && user.getUid().equals(restoredRatingDraft.getString("userId"))) {
            double[] criteria = restoredRatingDraft.getDoubleArray("criteria");
            if (criteria != null && criteria.length == Rating.CRITERIA_KEYS.length) {
                headerBinding.ratingPanel.setCriteriaValues(criteria[0], criteria[1], criteria[2]);
            }
            headerBinding.ratingPanel.setComment(restoredRatingDraft.getString("comment", ""));
            headerBinding.ratingPanel.setRatingVisibility(
                    restoredRatingDraft.getString("visibility", Rating.VISIBILITY_PUBLIC));
            Log.d(TAG, "평가 입력 복원 완료");
        }
        restoredRatingDraft = null;
    }

    // 작성자 프로필 등에서 차단/해제 후 돌아왔을 때 공개 평가 목록 필터를 다시 맞춘다.
    @Override
    protected void onResume() {
        super.onResume();
        refreshModerationFilters();
    }

    // 화면을 떠날 때(홈, 다른 화면, 닫기) 본 위치를 저장해 다음에 이어서 재생한다.
    // 작은 창(화면 속 화면)으로 계속 볼 때는 onStop에서 저장된다
    @Override
    protected void onStop() {
        super.onStop();
        if (binding != null) {
            binding.videoPlayer.saveWatchPosition();
        }
    }

    @Override
    protected void onDestroy() {
        Log.d(TAG, "onDestroy: changingConfigurations=" + isChangingConfigurations()
                + ", finishing=" + isFinishing());
        // Activity가 종료될 때 열려 있는 창도 닫아 Window 누수를 방지한다.
        if (ratingDeleteDialog != null) {
            ratingDeleteDialog.dismiss();
            ratingDeleteDialog = null;
        }
        // FirebaseUI는 LifecycleOwner를 따라 중지한다. 화면과 Adapter의 연결도 해제한다.
        if (binding != null) {
            binding.publicRatingList.setAdapter(null);
        }
        stopPortraitRelease();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // 가로 회전 시 영상 전체화면 모드로 전환하고, 세로로 돌리면 앱바와 평가 목록을 다시 보여 준다.
        applyFullscreenForOrientation(newConfig.orientation);
        Log.d(TAG, "onConfigurationChanged: orientation=" + newConfig.orientation
                + ", fullscreenMode=" + fullscreenMode);
    }

    // 가로 모드에서는 상단 앱바·목록·시스템 바를 숨기고 영상을 화면에 꽉 채운다.
    private void applyFullscreenForOrientation(int orientation) {
        if (binding == null) {
            return;
        }
        // 전체화면 버튼으로 들어간 동안은 세로·가로와 상관없이 전체화면으로 본다 (장주원)
        boolean landscape = orientation == Configuration.ORIENTATION_LANDSCAPE || playerFullscreen;
        fullscreenMode = landscape;

        int chromeVisibility = landscape ? View.GONE : View.VISIBLE;
        binding.videoAppBar.setVisibility(chromeVisibility);
        binding.videoDivider.setVisibility(chromeVisibility);
        binding.publicRatingSwipeRefresh.setVisibility(chromeVisibility);
        // 버튼 전체화면 중에는 영상이 video_fullscreen_container로 옮겨 가 있으므로 빈 플레이어 자리는 숨긴다
        binding.videoPlayer.setVisibility(playerFullscreen ? View.GONE : View.VISIBLE);
        binding.videoFullscreenContainer.setVisibility(playerFullscreen ? View.VISIBLE : View.GONE);

        ViewGroup.LayoutParams playerParams = binding.videoPlayer.getLayoutParams();
        if (landscape) {
            playerParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        } else if (shortsVideo) {
            playerParams.height = shortsPlayerHeight();   // 쇼츠는 세로로 길게
        } else {
            playerParams.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }
        binding.videoPlayer.setLayoutParams(playerParams);
        binding.videoPlayer.setFullscreen(landscape || shortsVideo);
        updateShortsNavigation();

        binding.getRoot().setBackgroundColor(ContextCompat.getColor(
                this, landscape ? R.color.accent_deep : R.color.bg_surface));

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (landscape) {
            controller.setSystemBarsBehavior(
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            controller.hide(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars());
        }
        ViewCompat.requestApplyInsets(binding.getRoot());
    }

    // ---------- 플레이어 전체화면 버튼 (장주원) ----------
    // 가로로 돌리는 전체화면(위 applyFullscreenForOrientation)은 그대로 두고,
    // 자동 회전이 꺼져 있어도 플레이어의 전체화면 버튼으로 가로 전체화면을 볼 수 있게 한다.

    private void setupPlayerFullscreen() {
        fullscreenBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                // 전체화면 중 뒤로 가기는 화면을 닫지 않고 전체화면만 끝낸다
                if (!binding.videoPlayer.exitFullscreen()) {
                    exitPlayerFullscreen();
                }
            }
        };
        getOnBackPressedDispatcher().addCallback(this, fullscreenBackCallback);

        binding.videoPlayer.setOnFullscreenListener(new VideoPlayerView.OnFullscreenListener() {
            @Override
            public void onEnterFullscreen(@NonNull View fullscreenView) {
                enterPlayerFullscreen(fullscreenView);
            }

            @Override
            public void onExitFullscreen() {
                exitPlayerFullscreen();
            }
        });
    }

    private void enterPlayerFullscreen(@NonNull View fullscreenView) {
        enteredFullscreenFromPortrait =
                getResources().getConfiguration().orientation != Configuration.ORIENTATION_LANDSCAPE;
        playerFullscreen = true;
        stopPortraitRelease();
        binding.videoFullscreenContainer.removeAllViews();
        binding.videoFullscreenContainer.addView(fullscreenView, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fullscreenBackCallback.setEnabled(true);
        applyFullscreenForOrientation(getResources().getConfiguration().orientation);
        // 쇼츠는 세로 전체화면, 나머지는 휴대폰을 어느 쪽으로 눕혀도 가로로 보이게 고정한다
        setRequestedOrientation(shortsVideo
                ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void exitPlayerFullscreen() {
        if (!playerFullscreen) {
            return;
        }
        playerFullscreen = false;
        binding.videoFullscreenContainer.removeAllViews();
        fullscreenBackCallback.setEnabled(false);
        if (enteredFullscreenFromPortrait) {
            // 세로에서 들어왔으면 세로로 돌아간다. 휴대폰을 아직 눕혀 들고 있어도 다시 가로가 되지 않게
            // 세로로 잠가 두었다가, 휴대폰을 바로 세우면 잠금을 풀어 돌려서 보는 전체화면도 계속 쓸 수 있게 한다
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            startPortraitRelease();
        } else {
            // 가로로 돌려 보던 중에 눌렀으면 원래대로 회전을 따른다
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
        applyFullscreenForOrientation(getResources().getConfiguration().orientation);
    }

    private void startPortraitRelease() {
        if (portraitReleaseListener == null) {
            portraitReleaseListener = new OrientationEventListener(this) {
                @Override
                public void onOrientationChanged(int degrees) {
                    if (degrees == ORIENTATION_UNKNOWN) {
                        return;
                    }
                    // 0도 = 휴대폰을 바로 세운 상태
                    if (degrees <= 20 || degrees >= 340) {
                        stopPortraitRelease();
                        if (!playerFullscreen) {
                            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                        }
                    }
                }
            };
        }
        if (portraitReleaseListener.canDetectOrientation()) {
            portraitReleaseListener.enable();
        }
    }

    private void stopPortraitRelease() {
        if (portraitReleaseListener != null) {
            portraitReleaseListener.disable();
        }
    }

    private void makeToast(@StringRes int messageResId) {
        Toast.makeText(this, messageResId, LENGTH_SHORT).show();
    }
}
