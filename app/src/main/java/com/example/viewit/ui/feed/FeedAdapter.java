package com.example.viewit.ui.feed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.viewit.ui.common.AuthorViews;
import com.example.viewit.ui.common.ProfileLinks;
import com.example.viewit.R;
import com.example.viewit.data.FeedPagingSamples;
import com.example.viewit.data.FollowingFeedSamples;
import com.example.viewit.data.VideoRepository;
import com.example.viewit.data.model.FirestorePaths;
import com.example.viewit.data.model.Rating;
import com.example.viewit.data.model.SimilarUser;
import com.example.viewit.data.model.User;
import com.example.viewit.data.model.Video;
import com.example.viewit.databinding.ItemFeedPostBinding;
import com.example.viewit.databinding.ItemFeedSimilarUsersBinding;
import com.example.viewit.ui.common.DurationFormat;
import com.example.viewit.ui.common.ModerationMenuHelper;
import com.example.viewit.ui.common.RatingFormat;
import com.example.viewit.ui.common.ThumbnailLoader;
import com.example.viewit.ui.common.TimeAgoFormat;
import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// 1. 수업 실습 형태: ViewHolder 클래스를 위에 먼저 배치한다.
class FeedViewHolder extends RecyclerView.ViewHolder {
    private final ItemFeedPostBinding itemBinding;
    private final VideoRepository videoRepository;
    private final FeedAdapter.OnItemClickListener itemClickListener;
    private final Set<String> watchLaterVideoIds;
    int bindingGeneration;
    private String boundAuthorName = "";
    private String boundVideoTitle = "";
    private String boundVideoMeta = "";
    private String boundThumbnailUrl = "";

    //생성자 호출
    public FeedViewHolder(@NonNull ItemFeedPostBinding itemBinding,
                          @NonNull VideoRepository videoRepository,
                          @Nullable FeedAdapter.OnItemClickListener itemClickListener,
                          @NonNull Set<String> watchLaterVideoIds) {
        super(itemBinding.getRoot());
        this.itemBinding = itemBinding;
        this.videoRepository = videoRepository;
        this.itemClickListener = itemClickListener;
        this.watchLaterVideoIds = watchLaterVideoIds;
        // 피드 작성자 줄은 사진을 32dp로 줄이고 "이름 · 1일" 한 줄만 쓴다 (장주원)
        int avatarSize = itemBinding.getRoot().getResources().getDimensionPixelSize(R.dimen.feed_avatar);
        for (View v : new View[]{itemBinding.feedAuthor.authorAvatar, itemBinding.feedAuthor.authorPhoto}) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.width = avatarSize;
            lp.height = avatarSize;
            v.setLayoutParams(lp);
        }
        itemBinding.feedAuthor.authorAvatar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        itemBinding.feedAuthor.authorMeta.setVisibility(View.GONE);
        itemBinding.feedAuthor.authorName.setTextAppearance(R.style.TextAppearance_Viewit_Body);   // 굵게는 이름 부분만
        // 접힌 한줄평은 본문이나 "더 보기"를 누르면 펼친다
        View.OnClickListener expand = v -> {
            itemBinding.feedReview.setMaxLines(Integer.MAX_VALUE);
            itemBinding.feedReviewMore.setVisibility(View.GONE);
        };
        itemBinding.feedReview.setOnClickListener(expand);
        itemBinding.feedReviewMore.setOnClickListener(expand);
    }

    // 카드 1개 뷰에 데이터를 연결(바인딩)하는 메서드
    public void bind(Rating rating) {
        final int generation = ++bindingGeneration;
        Context context = itemBinding.getRoot().getContext();
        final String timeText = rating.getCreatedAt() == null
                ? context.getString(R.string.feed_unknown_time)
                : TimeAgoFormat.format(context, rating.getCreatedAt().toDate(), new Date());

        // 1) 기본 평가 데이터 채우기: 별점 알약 "★ 4.5" + 한줄평(두 줄까지), 좋아요·댓글 수는 아이콘 옆
        //    세부 기준 점수는 피드에서는 빼고 영상 상세에서 보여 준다 (장주원)
        itemBinding.feedRating.setText(context.getString(
                R.string.feed_rating_pill, RatingFormat.scoreNumber(rating.getScore())));
        String comment = rating.getComment();
        boolean hasComment = comment != null && !comment.trim().isEmpty();
        itemBinding.feedReview.setMaxLines(2);
        itemBinding.feedReview.setText(hasComment ? comment.trim() : "");
        itemBinding.feedReview.setVisibility(hasComment ? View.VISIBLE : View.GONE);
        itemBinding.feedReviewMore.setVisibility(View.GONE);
        if (hasComment) {
            // 두 줄에서 잘렸을 때만 "더 보기"
            itemBinding.feedReview.post(() -> {
                if (!isCurrentBinding(generation)) {
                    return;
                }
                Layout layout = itemBinding.feedReview.getLayout();
                boolean cut = layout != null && layout.getLineCount() > 0
                        && layout.getEllipsisCount(layout.getLineCount() - 1) > 0;
                itemBinding.feedReviewMore.setVisibility(cut ? View.VISIBLE : View.GONE);
            });
        }
        updateLike(rating);
        updateWatchLater(rating);
        loadLikeStatus(rating, generation);
        loadWatchLaterStatus(rating, generation);

        // 2) 비동기 조회 전 기본 뷰 초기화 (재사용 찌꺼기 방지)
        boundAuthorName = "";
        boundVideoTitle = "";
        boundVideoMeta = "";
        boundThumbnailUrl = "";
        showAuthor(null, timeText);
        itemBinding.feedVideoTitle.setText(R.string.feed_video_loading);
        itemBinding.feedVideoMetadata.setText("");
        itemBinding.feedThumbnail.thumbnailDuration.setText("");
        itemBinding.feedThumbnail.thumbnailDuration.setVisibility(View.GONE);
        ThumbnailLoader.load(itemBinding.feedThumbnail.thumbnailImage, null);

        // 3) 작성자 정보(닉네임, 프로필) 비동기 조회
        loadAuthor(rating.getUserId(), timeText, generation);

        // 4) 영상 정보(썸네일, 제목 등) 비동기 조회
        final boolean pagingSample = FeedPagingSamples.isSample(rating)
                || FollowingFeedSamples.isSample(rating);
        if (pagingSample) {
            String id = rating.getVideoId();
            itemBinding.feedVideoTitle.setText(context.getString(
                    R.string.feed_paging_video_title, id.substring(id.lastIndexOf('-') + 1)));
            itemBinding.feedVideoMetadata.setText(R.string.feed_paging_video_metadata);
        } else {
            loadVideo(rating.getVideoId(), generation);
        }

        // 5) 카드 클릭 이벤트 연결 (클릭 시 상세 화면으로 이동하도록 콜백 호출)
        View.OnClickListener clickListener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pagingSample) {
                    return;
                }
                if (itemClickListener != null) {
                    itemClickListener.onItemClick(rating);
                }
            }
        };
        itemBinding.feedThumbnail.getRoot().setOnClickListener(clickListener);
        // 작성자를 누르면 그 사람 프로필로 (샘플 평가는 실제 사람이 아니라 막는다) (장주원)
        ProfileLinks.bind(itemBinding.feedAuthor.authorLink, pagingSample ? null : rating.getUserId());
        // 다른 사람 리뷰의 ⋮ 메뉴(숨기기·신고·차단) 표시 (5.5, 6.3)
        boolean showMore = !pagingSample && ModerationMenuHelper.canModerate(rating.getUserId());
        itemBinding.feedAuthor.authorMore.setVisibility(showMore ? View.VISIBLE : View.GONE);
        if (showMore) {
            itemBinding.feedAuthor.authorMore.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (itemClickListener != null) {
                        itemClickListener.onMoreClick(v, rating, boundAuthorName);
                    }
                }
            });
        } else {
            itemBinding.feedAuthor.authorMore.setOnClickListener(null);
        }
        itemBinding.feedVideoRow.setOnClickListener(clickListener);
        // 1) 좋아요 버튼 클릭
        itemBinding.feedLike.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pagingSample) return;
                if (itemClickListener != null) {
                    //어뎁터에 전달하면, new로 어뎁터를 생성해서, 외부에서 정보를 받는다.
                    itemClickListener.onLikeClick(rating);
                }
            }
        });
        // 2) 댓글 버튼 클릭
        itemBinding.feedComment.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pagingSample) return;
                if (itemClickListener != null) {
                    itemClickListener.onCommentClick(rating);
                }
            }
        });
        // 3) 공유 버튼 클릭
        itemBinding.feedShare.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if(pagingSample) return;
                if(itemClickListener != null) {
                    itemClickListener.onShareClick(rating,boundAuthorName,boundVideoTitle);
                }
            }
        });
        // 4) 나중에 보기 버튼 클릭
        itemBinding.feedWatchLater.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (pagingSample) return;
                if (itemClickListener != null) {
                    boolean alreadySaved = rating.getVideoId() != null
                            && watchLaterVideoIds.contains(rating.getVideoId());
                    itemClickListener.onWatchLaterClick(
                            rating,
                            boundVideoTitle,
                            boundVideoMeta,
                            boundThumbnailUrl,
                            alreadySaved);
                }
            }
        });
    }

    // 💡 부분 업데이트(Payload): 전체 재로딩 없이 좋아요 텍스트 및 빨간 하트 상태 변경
    void updateLike(Rating rating) {
        Context context = itemBinding.getRoot().getContext();
        boolean liked = rating.isLikedByCurrentUser();

        int iconRes = liked ? R.drawable.ic_heart : R.drawable.ic_heart_outline;
        int colorRes = liked ? R.color.positive : R.color.text_primary;

        itemBinding.feedLikeIcon.setImageResource(iconRes);
        ImageViewCompat.setImageTintList(itemBinding.feedLikeIcon,
                ColorStateList.valueOf(ContextCompat.getColor(context, colorRes)));
        updateCounts(rating);
    }

    // 아이콘 옆 숫자: 좋아요 수·댓글 수 (0이면 숫자 없이 아이콘만, 인스타그램처럼) (장주원)
    void updateCounts(Rating rating) {
        showCount(itemBinding.feedLikeCount, rating.getLikeCount());
        showCount(itemBinding.feedCommentCount, rating.getCommentCount());
    }

    private static void showCount(TextView view, long count) {
        if (count > 0) {
            view.setText(String.valueOf(count));
            view.setVisibility(View.VISIBLE);
        } else {
            view.setVisibility(View.GONE);
        }
    }

    private void loadLikeStatus(Rating rating, int generation) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        if (current == null || rating == null || rating.getId() == null || rating.getId().isEmpty()) {
            return;
        }
        FirebaseFirestore.getInstance().collection(FirestorePaths.RATINGS)
                .document(rating.getId())
                .collection("likes")
                .document(current.getUid())
                .get()
                .addOnSuccessListener(new OnSuccessListener<DocumentSnapshot>() {
                    @Override
                    public void onSuccess(DocumentSnapshot snapshot) {
                        if (!isCurrentBinding(generation)) {
                            return;
                        }
                        if (snapshot.exists()) {
                            rating.setLikedByCurrentUser(true);
                            updateLike(rating);
                        }
                    }
                });
    }

    // 부분 업데이트(Payload): 나중에 보기 아이콘(채움/테두리)만 갱신한다.
    void updateWatchLater(Rating rating) {
        Context context = itemBinding.getRoot().getContext();
        String videoId = rating != null ? rating.getVideoId() : null;
        boolean saved = videoId != null && watchLaterVideoIds.contains(videoId);

        int iconRes = saved ? R.drawable.ic_bookmark : R.drawable.ic_bookmark_outline;
        itemBinding.feedWatchLater.setImageResource(iconRes);
        ImageViewCompat.setImageTintList(itemBinding.feedWatchLater,
                ColorStateList.valueOf(ContextCompat.getColor(context, R.color.text_primary)));
    }

    private void loadWatchLaterStatus(Rating rating, int generation) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        if (current == null || rating == null
                || rating.getVideoId() == null || rating.getVideoId().isEmpty()
                || rating.getVideoId().contains("/")) {
            return;
        }
        final String videoId = rating.getVideoId();
        FirebaseFirestore.getInstance()
                .collection(FirestorePaths.USERS)
                .document(current.getUid())
                .collection(FirestorePaths.WATCH_LATER)
                .document(videoId)
                .get()
                .addOnSuccessListener(new OnSuccessListener<DocumentSnapshot>() {
                    @Override
                    public void onSuccess(DocumentSnapshot snapshot) {
                        if (!isCurrentBinding(generation)) {
                            return;
                        }
                        if (snapshot.exists()) {
                            watchLaterVideoIds.add(videoId);
                        } else {
                            watchLaterVideoIds.remove(videoId);
                        }
                        updateWatchLater(rating);
                    }
                });
    }

    private boolean isCurrentBinding(int generation) {
        return generation == bindingGeneration;
    }

    private void showAuthor(@Nullable User user, String timeText) {
        Context context = itemBinding.getRoot().getContext();
        String name = user == null ? null : user.getDisplayName();
        if (name == null || name.trim().isEmpty()) {
            name = context.getString(R.string.feed_unknown_author);
        } else {
            name = name.trim();
        }
        boundAuthorName = name;
        // "도도 · 1일": 이름은 굵게, 시각은 회색 (아이디 줄은 피드에서 뺌) (장주원)
        SpannableString line = new SpannableString(context.getString(R.string.feed_author_time, name, timeText));
        line.setSpan(new StyleSpan(Typeface.BOLD), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line.setSpan(new ForegroundColorSpan(ContextCompat.getColor(context, R.color.text_secondary)),
                name.length(), line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        line.setSpan(new AbsoluteSizeSpan(13, true), name.length(), line.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        itemBinding.feedAuthor.authorName.setText(line);
        itemBinding.feedAuthor.authorAvatar.setText(
                name.substring(0, name.offsetByCodePoints(0, 1)));
        AuthorViews.showPhoto(itemBinding.feedAuthor, user == null ? null : user.getPhotoUrl());   // 프로필 사진 (장주원)
    }

    private void loadAuthor(String userId, String timeText, int generation) {
        if (userId == null || userId.isEmpty() || userId.contains("/")) {
            return;
        }
        FirebaseFirestore.getInstance().collection("users").document(userId).get()
                .addOnSuccessListener(new OnSuccessListener<DocumentSnapshot>() {
                    @Override
                    public void onSuccess(DocumentSnapshot snapshot) {
                        if (!isCurrentBinding(generation)) {
                            return;
                        }
                        try {
                            User user = snapshot.exists() ? snapshot.toObject(User.class) : null;
                            showAuthor(user, timeText);
                        } catch (RuntimeException ignored) {
                        }
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(@NonNull Exception error) {
                    }
                });
    }

    private void loadVideo(String videoId, int generation) {
        if (videoId == null || videoId.isEmpty() || videoId.contains("/")) {
            itemBinding.feedVideoTitle.setText(R.string.feed_video_unavailable);
            return;
        }
        videoRepository.getVideo(videoId, new VideoRepository.Callback<Video>() {
            @Override
            public void onSuccess(Video video) {
                if (!isCurrentBinding(generation)) {
                    return;
                }
                Context context = itemBinding.getRoot().getContext();
                String duration = DurationFormat.format(video.getDurationSeconds());
                boundVideoTitle = video.getTitle() != null ? video.getTitle() : "";
                itemBinding.feedVideoTitle.setText(video.getTitle());
                String channel = video.getChannelTitle();
                String metaText = channel == null || channel.isEmpty() ? duration
                        : context.getString(R.string.video_meta, channel, duration);
                boundVideoMeta = metaText;
                boundThumbnailUrl = video.getThumbnailUrl() != null ? video.getThumbnailUrl() : "";
                itemBinding.feedVideoMetadata.setText(metaText);
                itemBinding.feedThumbnail.thumbnailDuration.setText(duration);
                itemBinding.feedThumbnail.thumbnailDuration.setVisibility(View.VISIBLE);
                ThumbnailLoader.load(
                        itemBinding.feedThumbnail.thumbnailImage, video.getThumbnailUrl());
            }

            @Override
            public void onError(@NonNull Exception error) {
                if (!isCurrentBinding(generation)) {
                    return;
                }
                itemBinding.feedVideoTitle.setText(R.string.feed_video_unavailable);
            }
        });
    }
}

// 3. 피드 중간 "나와 취향이 비슷한 사람" 카드 한 장. 사람 목록은 가로 RecyclerView(SimilarUserAdapter)
class SimilarUsersViewHolder extends RecyclerView.ViewHolder {
    private final SimilarUserAdapter adapter;

    SimilarUsersViewHolder(@NonNull ItemFeedSimilarUsersBinding binding, @NonNull SimilarUserAdapter.Listener listener) {
        super(binding.getRoot());
        adapter = new SimilarUserAdapter(listener);
        binding.similarList.setLayoutManager(
                new LinearLayoutManager(binding.getRoot().getContext(), LinearLayoutManager.HORIZONTAL, false));
        binding.similarList.setAdapter(adapter);
    }

    void bind(@NonNull List<SimilarUser> users) {
        adapter.setUsers(users);
    }
}

// 2. 수업 실습 형태: ViewHolder 다음에 Adapter 클래스를 배치한다.
// 2026-12-07(김도엽): 게시글 사이에 "나와 취향이 비슷한 사람" 카드를 끼운다.
// 카드는 게시글 5개 뒤에 첫 장, 그 뒤 15개마다 한 장. 추천 인원을 5명씩 나눠 카드마다 다른 사람을 보여 준다.
// 목록(ratings)에는 게시글만 있고, 카드 위치는 여기서 계산한다. 그래서 밖에서 쓰는 번호는 모두 게시글 번호다.
public class FeedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public static final String PAYLOAD_LIKE_CHANGED = "LIKE_CHANGED";
    public static final String PAYLOAD_WATCH_LATER_CHANGED = "WATCH_LATER_CHANGED";
    public static final String PAYLOAD_COUNTS_CHANGED = "COUNTS_CHANGED";   // 아이콘 옆 좋아요·댓글 수만 다시 그림 (장주원)

    private static final int TYPE_POST = 0;
    private static final int TYPE_SIMILAR = 1;
    static final int FIRST_SLOT_AFTER = 5;    // 첫 카드 앞 게시글 수
    static final int SLOT_EVERY = 15;         // 카드 사이 게시글 수
    static final int USERS_PER_SLOT = 5;      // 카드 한 장의 인원

    private final List<Rating> ratings;
    private final VideoRepository videoRepository;
    private final OnItemClickListener itemClickListener;
    private final Set<String> watchLaterVideoIds = new HashSet<>();
    private final List<SimilarUser> similarUsers = new ArrayList<>();
    private SimilarUserAdapter.Listener similarListener;

    //생성자
    public FeedAdapter(List<Rating> ratings, VideoRepository videoRepository, OnItemClickListener itemClickListener) {
        this.ratings = ratings;
        this.videoRepository = videoRepository;
        this.itemClickListener = itemClickListener;
    }

    // ---------- 취향 비슷한 사람 카드 ----------

    public interface OnSimilarUserListener {
        void onSimilarUserClick(@NonNull SimilarUser user);

        void onSimilarFollowClick(@NonNull SimilarUser user);
    }

    public void setOnSimilarUserListener(@NonNull OnSimilarUserListener listener) {
        similarListener = new SimilarUserAdapter.Listener() {
            @Override
            public void onUserClick(@NonNull SimilarUser user) {
                listener.onSimilarUserClick(user);
            }

            @Override
            public void onFollowClick(@NonNull SimilarUser user) {
                listener.onSimilarFollowClick(user);
            }
        };
    }

    // 추천 목록을 바꾼다 (비우면 카드가 사라진다)
    public void setSimilarUsers(@NonNull List<SimilarUser> users) {
        similarUsers.clear();
        similarUsers.addAll(users);
        notifyDataSetChanged();
    }

    // 카드 안 팔로우 버튼 모양만 다시 그린다
    public void notifySimilarUsersChanged() {
        int slots = activeSlots();
        for (int k = 0; k < slots; k++) {
            notifyItemChanged(slotPosition(k));
        }
    }

    // 추천 인원으로 만들 수 있는 카드 수
    private int slotCapacity() {
        return (similarUsers.size() + USERS_PER_SLOT - 1) / USERS_PER_SLOT;
    }

    // 지금 보이는 카드 수: 카드 앞에 게시글이 다 채워졌을 때만 보인다
    private int activeSlots() {
        int capacity = slotCapacity();
        int slots = 0;
        while (slots < capacity && ratings.size() >= FIRST_SLOT_AFTER + SLOT_EVERY * slots) {
            slots++;
        }
        return slots;
    }

    // k번째 카드의 목록 위치
    private static int slotPosition(int k) {
        return FIRST_SLOT_AFTER + SLOT_EVERY * k + k;
    }

    // 목록 위치가 카드면 몇 번째 카드인지, 아니면 -1
    private int slotAt(int position) {
        int slots = activeSlots();
        for (int k = 0; k < slots; k++) {
            if (slotPosition(k) == position) return k;
        }
        return -1;
    }

    // 목록 위치 → 게시글 번호
    private int ratingIndexAt(int position) {
        int slots = activeSlots();
        int before = 0;
        for (int k = 0; k < slots; k++) {
            if (slotPosition(k) < position) before++;
        }
        return position - before;
    }

    // 게시글 번호 → 목록 위치
    private int positionOfRating(int index) {
        int slots = activeSlots();
        int before = 0;
        for (int k = 0; k < slots; k++) {
            if (FIRST_SLOT_AFTER + SLOT_EVERY * k <= index) before++;
        }
        return index + before;
    }

    private List<SimilarUser> usersOfSlot(int k) {
        int from = k * USERS_PER_SLOT;
        int to = Math.min(from + USERS_PER_SLOT, similarUsers.size());
        return from < to ? new ArrayList<>(similarUsers.subList(from, to)) : new ArrayList<>();
    }

    // ---------- RecyclerView ----------

    @Override
    public int getItemViewType(int position) {
        return slotAt(position) >= 0 ? TYPE_SIMILAR : TYPE_POST;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_SIMILAR) {
            ItemFeedSimilarUsersBinding binding = ItemFeedSimilarUsersBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false);
            SimilarUserAdapter.Listener listener = similarListener != null ? similarListener
                    : new SimilarUserAdapter.Listener() {
                        @Override
                        public void onUserClick(@NonNull SimilarUser user) {
                        }

                        @Override
                        public void onFollowClick(@NonNull SimilarUser user) {
                        }
                    };
            return new SimilarUsersViewHolder(binding, listener);
        }
        ItemFeedPostBinding itemBinding = ItemFeedPostBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new FeedViewHolder(itemBinding, videoRepository, itemClickListener, watchLaterVideoIds);
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof SimilarUsersViewHolder) {
            ((SimilarUsersViewHolder) holder).bind(usersOfSlot(slotAt(position)));
            return;
        }
        // 수업 실습처럼 holder.bind()를 호출하여 행 데이터를 채운다.
        ((FeedViewHolder) holder).bind(ratings.get(ratingIndexAt(position)));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, @NonNull List<Object> payloads) {
        if (!payloads.isEmpty() && holder instanceof FeedViewHolder) {
            // 페이로드(부분 갱신)인 경우 프로필/썸네일 재로딩 없이 해당 반응 버튼만 갱신
            FeedViewHolder post = (FeedViewHolder) holder;
            Rating rating = ratings.get(ratingIndexAt(position));
            if (payloads.contains(PAYLOAD_WATCH_LATER_CHANGED)) {
                post.updateWatchLater(rating);
            }
            if (payloads.contains(PAYLOAD_LIKE_CHANGED)) {
                post.updateLike(rating);
            }
            if (payloads.contains(PAYLOAD_COUNTS_CHANGED)) {
                post.updateCounts(rating);
            }
        } else {
            super.onBindViewHolder(holder, position, payloads);
        }
    }

    // 댓글 바텀시트에서 댓글이 등록(+1)되거나 삭제(-1)됐을 때 해당 카드의 댓글 수만 갱신한다.
    public void adjustCommentCount(@Nullable String ratingId, int delta) {
        if (ratingId == null || ratingId.isEmpty() || delta == 0) {
            return;
        }
        for (int i = 0; i < ratings.size(); i++) {
            Rating rating = ratings.get(i);
            if (rating != null && ratingId.equals(rating.getId())) {
                rating.setCommentCount(Math.max(0L, rating.getCommentCount() + delta));
                notifyRatingChanged(i, PAYLOAD_COUNTS_CHANGED);
                return;
            }
        }
    }

    @Override
    public int getItemCount() {
        return ratings.size() + activeSlots();
    }

    // 게시글 번호(index)의 카드 하나만 부분 갱신한다 (좋아요 등)
    public void notifyRatingChanged(int index, @NonNull Object payload) {
        if (index < 0 || index >= ratings.size()) return;
        notifyItemChanged(positionOfRating(index), payload);
    }

    public interface OnItemClickListener {
        void onItemClick(Rating rating);
        void onLikeClick(Rating rating);         // 좋아요 클릭 (좋아요 수 토글/증가)
        void onCommentClick(Rating rating);      // 댓글 버튼 클릭 (댓글 바텀시트/화면 이동)
        void onShareClick(Rating rating, String authorName, String videoTitle); // 공유 버튼 클릭 (공유 바텀시트 열기)
        void onWatchLaterClick(Rating rating, String videoTitle, String videoMeta,
                               String thumbnailUrl, boolean alreadySaved); // 나중에 보기 클릭 (저장 바텀시트 열기)
        void onMoreClick(View anchor, Rating rating, String authorName); // ⋮ 메뉴 (숨기기·신고·차단)
    }

    // 숨김 처리된 리뷰 한 개를 목록에서 즉시 제거하고 이전 게시글 번호를 돌려준다(실행 취소용).
    // 게시글이 빠지면 카드 위치도 바뀔 수 있어서 목록 전체를 다시 그린다.
    public int removeRatingById(@Nullable String ratingId) {
        if (ratingId == null || ratingId.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < ratings.size(); i++) {
            if (ratingId.equals(ratings.get(i).getId())) {
                ratings.remove(i);
                notifyDataSetChanged();
                return i;
            }
        }
        return -1;
    }

    // 실행 취소 시 숨겼던 리뷰를 원래 게시글 번호에 되돌린다.
    public void restoreRating(int index, @NonNull Rating rating) {
        int clamped = Math.max(0, Math.min(index, ratings.size()));
        ratings.add(clamped, rating);
        notifyDataSetChanged();
    }

    // 차단한 사용자의 리뷰를 현재 목록에서 모두 제거한다.
    public boolean removeRatingsByUser(@Nullable String userId) {
        if (userId == null || userId.isEmpty()) {
            return false;
        }
        boolean removed = false;
        for (int i = ratings.size() - 1; i >= 0; i--) {
            if (userId.equals(ratings.get(i).getUserId())) {
                ratings.remove(i);
                removed = true;
            }
        }
        // 차단한 사람이 추천 카드에 있으면 같이 뺀다
        for (int i = similarUsers.size() - 1; i >= 0; i--) {
            if (userId.equals(similarUsers.get(i).getUid())) {
                similarUsers.remove(i);
                removed = true;
            }
        }
        if (removed) {
            notifyDataSetChanged();
        }
        return removed;
    }

    // 바텀시트에서 나중에 보기 상태가 바뀌었을 때 같은 영상을 참조하는 피드 카드들의 북마크 아이콘을 갱신한다.
    public void setVideoWatchLater(@Nullable String videoId, boolean saved) {
        if (videoId == null || videoId.isEmpty()) {
            return;
        }
        if (saved) {
            watchLaterVideoIds.add(videoId);
        } else {
            watchLaterVideoIds.remove(videoId);
        }
        for (int i = 0; i < ratings.size(); i++) {
            Rating rating = ratings.get(i);
            if (videoId.equals(rating.getVideoId())) {
                notifyItemChanged(positionOfRating(i), PAYLOAD_WATCH_LATER_CHANGED);
            }
        }
    }

    public void clear() {
        int size = getItemCount();
        ratings.clear();
        watchLaterVideoIds.clear();
        if (size > 0) {
            notifyItemRangeRemoved(0, size);
        }
    }

    // 다음 페이지 추가. 새로 생기는 카드도 항상 기존 줄 뒤에 붙으므로 늘어난 만큼만 알린다
    public void addPage(List<Rating> page) {
        int before = getItemCount();
        ratings.addAll(page);
        int after = getItemCount();
        if (after > before) {
            notifyItemRangeInserted(before, after - before);
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof FeedViewHolder) {
            ((FeedViewHolder) holder).bindingGeneration++;
        }
        super.onViewRecycled(holder);
    }
}
