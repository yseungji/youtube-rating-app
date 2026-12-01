package com.example.viewit.ui.category;

import android.content.Intent;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.viewit.R;
import com.example.viewit.data.model.Video;
import com.example.viewit.databinding.ItemCategoryVideoBinding;
import com.example.viewit.ui.common.DurationFormat;
import com.example.viewit.ui.common.RatingFormat;
import com.example.viewit.ui.common.ThumbnailLoader;
import com.example.viewit.ui.videodetail.VideoDetailActivity;

import java.util.ArrayList;
import java.util.List;

// 카테고리 목록의 영상 한 줄(item_category_video.xml)을 맡는 ViewHolder
class CategoryVideoViewHolder extends RecyclerView.ViewHolder {

    private final ItemCategoryVideoBinding itemBinding;
    private final CategoryVideoAdapter.OnMoreClickListener moreListener;
    private final List<Video> list;   // 지금 화면에 보이는 목록 (전/다음·자동 재생 순서로 넘긴다)

    CategoryVideoViewHolder(@NonNull ItemCategoryVideoBinding itemBinding,
                            CategoryVideoAdapter.OnMoreClickListener moreListener,
                            List<Video> list) {
        super(itemBinding.getRoot());
        this.itemBinding = itemBinding;
        this.moreListener = moreListener;
        this.list = list;
    }

    // 목록 안에서 누른 영상과 같은 종류(쇼츠끼리, 롱폼끼리) ID만 순서대로 (영상 상세의 ‹ › 버튼·자동 재생에 쓴다)
    private ArrayList<String> playQueue(boolean shorts) {
        ArrayList<String> ids = new ArrayList<>();
        for (Video v : list) {
            if (v.isShorts() == shorts && v.getVideoId() != null) ids.add(v.getVideoId());
        }
        return ids;
    }

    // 영상 하나의 내용을 한 줄에 채운다
    void bind(Video video) {
        ThumbnailLoader.load(itemBinding.categoryVideoThumbnail, video.getThumbnailUrl());
        itemBinding.categoryVideoDuration.setText(DurationFormat.format(video.getDurationSeconds()));
        itemBinding.categoryVideoTitle.setText(video.getTitle());
        itemBinding.categoryVideoChannel.setText(video.getChannelTitle());
        //평가의 유무에 따라 출력 메세지를 다르게 했다.
        long count = video.getPublicRatingCount();
        android.content.Context context = itemBinding.getRoot().getContext();
        if (count > 0) {
            String average = RatingFormat.averageText(video.getRatingAverage(), count);
            itemBinding.categoryVideoRating.setText(context.getString(R.string.category_rating, average, count));
            itemBinding.categoryVideoRating.setBackgroundResource(R.drawable.bg_rating_pill);
            itemBinding.categoryVideoRating.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.brand_orange));
        } else {
            itemBinding.categoryVideoRating.setText(R.string.category_no_rating);
            itemBinding.categoryVideoRating.setBackgroundResource(R.drawable.bg_rating_pill_empty);
            itemBinding.categoryVideoRating.setTextColor(androidx.core.content.ContextCompat.getColor(context, R.color.text_secondary));
        }
        itemBinding.categoryVideoShorts.setVisibility(video.isShorts() ? android.view.View.VISIBLE : android.view.View.GONE);
        //카테고리 fragement에서 영상 상세로 넘어갈 수 있다
        itemBinding.getRoot().setOnClickListener(v -> {
            Intent intent = new Intent(v.getContext(), VideoDetailActivity.class);
            intent.putExtra(VideoDetailActivity.EXTRA_VIDEO_ID, video.getVideoId());
            intent.putStringArrayListExtra(VideoDetailActivity.EXTRA_PLAY_QUEUE, playQueue(video.isShorts()));
            v.getContext().startActivity(intent);
        });
        // ⋮ → 관심 없음 메뉴 (리스너가 없으면 숨김)
        if (moreListener == null) {
            itemBinding.categoryVideoMore.setVisibility(android.view.View.GONE);
        } else {
            itemBinding.categoryVideoMore.setVisibility(android.view.View.VISIBLE);
            itemBinding.categoryVideoMore.setOnClickListener(v -> moreListener.onMoreClick(v, video));
        }
    }
}

// 카테고리 영상 목록 어댑터
public class CategoryVideoAdapter extends RecyclerView.Adapter<CategoryVideoViewHolder> {

    // ⋮를 눌렀을 때 (anchor = 메뉴를 띄울 버튼)
    public interface OnMoreClickListener {
        void onMoreClick(android.view.View anchor, Video video);
    }

    private final List<Video> videos;
    private final OnMoreClickListener moreListener;

    public CategoryVideoAdapter(List<Video> videos) {
        this(videos, null);
    }

    public CategoryVideoAdapter(List<Video> videos, OnMoreClickListener moreListener) {
        this.videos = videos;
        this.moreListener = moreListener;
    }

    @NonNull
    @Override
    public CategoryVideoViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCategoryVideoBinding itemCategoryVideoBinding = ItemCategoryVideoBinding.inflate(LayoutInflater.from(parent.getContext()),parent, false);
        return new CategoryVideoViewHolder(itemCategoryVideoBinding, moreListener, videos);
    }

    @Override
    public void onBindViewHolder(@NonNull CategoryVideoViewHolder holder, int position) {
        holder.bind(videos.get(position));
    }

    @Override
    public int getItemCount() {
        return videos.size();

    }
}
