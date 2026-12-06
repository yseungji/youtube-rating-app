package com.example.viewit.ui.common;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LifecycleOwner;

import com.example.viewit.R;
import com.example.viewit.data.WatchPositionStore;
import com.example.viewit.databinding.ViewVideoPlayerBinding;
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants;
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer;
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener;
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.FullscreenListener;
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions;

import kotlin.Unit;
import kotlin.jvm.functions.Function0;

// 앱 안 YouTube 플레이어 (4.2). 16:9 크기로, 화면이 멈추면 재생도 멈추고 화면이 끝나면 정리된다.
// 퍼가기가 막혔거나 재생할 수 없는 영상이면 플레이어 대신 안내 문구와 "YouTube에서 보기" 버튼을 보여 준다.
//
// 사용 예 (Activity의 onCreate):
//   binding.videoPlayer.load(this, videoId);                 // this = Activity (LifecycleOwner)
//   binding.videoPlayer.setThumbnailUrl(video.getThumbnailUrl()); // 재생 불가 안내 뒤에 깔 썸네일 (선택)
public class VideoPlayerView extends FrameLayout {

    // 영상 재생이 실제로 시작되었을 때(또는 퍼가기 불가 영상에서 YouTube 열기를 눌렀을 때) 알린다.
    public interface OnPlaybackStartedListener {
        void onPlaybackStarted(@NonNull String videoId);
    }

    // 영상을 끝까지 봤을 때 알린다 (쇼츠 자동 재생: 다음 쇼츠로 넘어가기)
    public interface OnPlaybackEndedListener {
        void onPlaybackEnded();
    }

    // 플레이어의 전체화면 버튼을 눌렀을 때 / 전체화면에서 나왔을 때 알린다 (장주원).
    // 전체화면 중에는 영상이 fullscreenView로 옮겨 가므로, 받는 쪽이 화면 가득한 곳에 붙여 줘야 보인다.
    public interface OnFullscreenListener {
        void onEnterFullscreen(@NonNull View fullscreenView);

        void onExitFullscreen();
    }

    // 플레이어를 아래로 끌어내렸을 때 알린다 (장주원). YouTube 앱처럼 영상을 작은 창으로 내릴 때 쓴다.
    // canSwipeDown()이 false면(쇼츠·전체화면 등) 손가락을 대는 순간부터 끌기를 보지 않고 터치를 플레이어에 그대로 넘긴다.
    public interface OnSwipeDownListener {
        boolean canSwipeDown();

        void onSwipeDown();
    }

    private final ViewVideoPlayerBinding binding;
    private String videoId;
    private boolean initialized;
    private boolean playbackNotified;
    private boolean playing;   // 지금 재생 중인지 (영상 상세에서 홈으로 나갈 때 화면 속 화면으로 띄울지)
    // 이어보기: 지금 위치·전체 길이(초). 일시정지·끝·화면을 떠날 때 WatchPositionStore에 저장한다
    private float currentSecond;
    private float durationSecond;
    @Nullable
    private OnPlaybackStartedListener playbackStartedListener;
    @Nullable
    private OnFullscreenListener fullscreenListener;
    @Nullable
    private OnPlaybackEndedListener playbackEndedListener;
    // 전체화면 중일 때만 값이 있다. 부르면 플레이어가 전체화면을 끝내고 onExitFullscreen이 온다
    @Nullable
    private Function0<Unit> exitFullscreenAction;

    // 아래로 끌기 (장주원): 이만큼(dp) 아래로, 옆보다 세로로 2배 넘게 움직이면 끌어내린 것으로 본다
    private static final float SWIPE_DOWN_DP = 64f;
    @Nullable
    private OnSwipeDownListener swipeDownListener;
    private final int touchSlop;
    private final float swipeDownDistance;
    private float swipeStartX;
    private float swipeStartY;
    private boolean swipeTracking;   // 이번 손가락에서 아래로 끌기를 보고 있는지
    private boolean swipeHandled;    // 이번 손가락은 끌어내리기로 썼으니 손을 뗄 때까지 플레이어에 안 넘김

    public VideoPlayerView(@NonNull Context context) {
        this(context, null);
    }

    public VideoPlayerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        swipeDownDistance = SWIPE_DOWN_DP * context.getResources().getDisplayMetrics().density;
        binding = ViewVideoPlayerBinding.inflate(LayoutInflater.from(context), this);
        binding.playerOpenYoutube.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (videoId != null) {
                    notifyPlaybackStarted();
                    YouTubeLinks.open(getContext(), videoId);
                }
            }
        });
    }

    public void setOnPlaybackStartedListener(@Nullable OnPlaybackStartedListener listener) {
        this.playbackStartedListener = listener;
    }

    public void setOnFullscreenListener(@Nullable OnFullscreenListener listener) {
        this.fullscreenListener = listener;
    }

    public void setOnPlaybackEndedListener(@Nullable OnPlaybackEndedListener listener) {
        this.playbackEndedListener = listener;
    }

    public void setOnSwipeDownListener(@Nullable OnSwipeDownListener listener) {
        this.swipeDownListener = listener;
    }

    // 플레이어 안은 YouTube 웹뷰라 터치를 웹뷰가 먼저 가져간다. 그래서 웹뷰에 넘기기 전(dispatchTouchEvent)에
    // 아래로 끄는지만 지켜보고, 끌어내렸으면 웹뷰에는 취소를 보내고 남은 터치는 삼킨다.
    // 누르기(재생·일시정지)와 진행 바를 옆으로 끌기는 그대로 웹뷰로 간다.
    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swipeStartX = event.getX();
                swipeStartY = event.getY();
                swipeHandled = false;
                swipeTracking = swipeDownListener != null && swipeDownListener.canSwipeDown();
                break;
            case MotionEvent.ACTION_MOVE:
                if (swipeTracking && !swipeHandled) {
                    float dx = event.getX() - swipeStartX;
                    float dy = event.getY() - swipeStartY;
                    if (dy >= swipeDownDistance && dy > Math.abs(dx) * 2) {
                        swipeTracking = false;
                        swipeHandled = true;
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        if (swipeDownListener != null) {
                            swipeDownListener.onSwipeDown();
                        }
                        return true;
                    }
                    // 옆으로 끌거나(진행 바) 위로 끌면 이번 손가락은 더 보지 않는다
                    if ((Math.abs(dx) > touchSlop && Math.abs(dx) > dy) || dy < -touchSlop) {
                        swipeTracking = false;
                    }
                }
                break;
            default:
                break;
        }
        if (swipeHandled) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                swipeHandled = false;
            }
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    // 전체화면 중이면 끝내고 true. 전체화면이 아니면 아무것도 안 하고 false (뒤로 가기 처리용)
    public boolean exitFullscreen() {
        if (exitFullscreenAction == null) {
            return false;
        }
        exitFullscreenAction.invoke();
        return true;
    }

    // 영상을 재생 대기 상태로 준비한다(자동 재생 안 함). 한 화면에서 한 번만 부른다.
    // owner의 수명에 맞춰 화면이 멈추면 일시정지, 화면이 끝나면 플레이어를 정리한다.
    public void load(@NonNull LifecycleOwner owner, @NonNull String videoId) {
        load(owner, videoId, false);
    }

    // autoplay가 true면 준비되자마자 재생한다 (쇼츠 자동 재생으로 다음 영상을 열 때)
    public void load(@NonNull LifecycleOwner owner, @NonNull String videoId, boolean autoplay) {
        if (initialized) {
            return;
        }
        initialized = true;
        this.videoId = videoId;
        owner.getLifecycle().addObserver(binding.playerYoutube);
        // 전체화면 버튼(fullscreen(1))을 켜면 리스너가 꼭 하나 있어야 한다 (없으면 라이브러리가 예외를 던짐)
        binding.playerYoutube.addFullscreenListener(new FullscreenListener() {
            @Override
            public void onEnterFullscreen(@NonNull View fullscreenView, @NonNull Function0<Unit> exitFullscreen) {
                exitFullscreenAction = exitFullscreen;
                if (fullscreenListener != null) {
                    fullscreenListener.onEnterFullscreen(fullscreenView);
                }
            }

            @Override
            public void onExitFullscreen() {
                exitFullscreenAction = null;
                if (fullscreenListener != null) {
                    fullscreenListener.onExitFullscreen();
                }
            }
        });

        IFramePlayerOptions options = new IFramePlayerOptions.Builder(getContext())
                .controls(1)
                .rel(0)          // 끝난 뒤 다른 채널의 추천 영상을 띄우지 않음
                .fullscreen(1)   // 플레이어 오른쪽 아래 전체화면 버튼 표시 (장주원)
                .build();
        binding.playerYoutube.initialize(new AbstractYouTubePlayerListener() {
            @Override
            public void onReady(@NonNull YouTubePlayer player) {
                // 전에 보던 위치가 있으면 거기서부터 (없으면 0초)
                float start = WatchPositionStore.get(getContext(), videoId);
                if (autoplay) {
                    player.loadVideo(videoId, start);
                } else {
                    player.cueVideo(videoId, start);
                }
            }

            @Override
            public void onCurrentSecond(@NonNull YouTubePlayer player, float second) {
                currentSecond = second;
            }

            @Override
            public void onVideoDuration(@NonNull YouTubePlayer player, float duration) {
                durationSecond = duration;
            }

            @Override
            public void onStateChange(@NonNull YouTubePlayer player,
                                      @NonNull PlayerConstants.PlayerState state) {
                playing = state == PlayerConstants.PlayerState.PLAYING
                        || state == PlayerConstants.PlayerState.BUFFERING;
                if (state == PlayerConstants.PlayerState.PAUSED) {
                    saveWatchPosition();
                } else if (state == PlayerConstants.PlayerState.ENDED && videoId != null) {
                    WatchPositionStore.clear(getContext(), videoId);   // 끝까지 봤으면 다음엔 처음부터
                    if (playbackEndedListener != null) {
                        playbackEndedListener.onPlaybackEnded();
                    }
                }
                if (state == PlayerConstants.PlayerState.PLAYING) {
                    notifyPlaybackStarted();
                }
            }

            @Override
            public void onError(@NonNull YouTubePlayer player, @NonNull PlayerConstants.PlayerError error) {
                showFallback(error == PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER
                        ? R.string.video_player_blocked : R.string.video_player_error);
            }
        }, options);
    }

    private void notifyPlaybackStarted() {
        if (playbackNotified || videoId == null) {
            return;
        }
        playbackNotified = true;
        if (playbackStartedListener != null) {
            playbackStartedListener.onPlaybackStarted(videoId);
        }
    }

    public boolean isPlaying() {
        return playing;
    }

    // 지금 본 위치를 저장한다 (영상 상세가 화면을 떠날 때도 부른다)
    public void saveWatchPosition() {
        if (videoId != null && currentSecond > 0) {
            WatchPositionStore.save(getContext(), videoId, currentSecond, durationSecond);
        }
    }

    // 가로 전체화면 여부에 맞춰 내부 YouTubePlayerView 높이를 화면 가득(matchParent) / 16:9(wrapContent)로 전환한다.
    public void setFullscreen(boolean fullscreen) {
        if (fullscreen) {
            binding.playerYoutube.matchParent();
        } else {
            binding.playerYoutube.wrapContent();
        }
    }

    // 재생할 수 없을 때 안내 뒤에 흐리게 깔 썸네일
    public void setThumbnailUrl(@Nullable String thumbnailUrl) {
        ThumbnailLoader.load(binding.playerFallbackThumbnail, thumbnailUrl);
    }

    private void showFallback(int messageRes) {
        binding.playerFallbackMessage.setText(messageRes);
        binding.playerFallback.setVisibility(View.VISIBLE);
        binding.playerYoutube.setVisibility(View.INVISIBLE); // 크기는 유지해 화면이 흔들리지 않게
    }
}
