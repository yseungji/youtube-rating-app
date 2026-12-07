package com.example.viewit.ui.comment;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.recyclerview.widget.RecyclerView;

import com.example.viewit.ui.common.AuthorViews;
import com.example.viewit.ui.common.ProfileLinks;
import com.example.viewit.databinding.ItemCommentHeaderBinding;

// 댓글 목록 맨 위 한 줄: 원본 평가 카드 + 상태 안내(불러오는 중·오류·빈 목록).
// ConcatAdapter로 CommentAdapter 앞에 붙여서, 키보드가 올라와도 카드가 댓글과 함께 스크롤되게 한다.
public class CommentHeaderAdapter extends RecyclerView.Adapter<CommentHeaderAdapter.HeaderViewHolder> {

    private boolean hasReview = false;
    private String authorName = "";
    private String avatarText = "";
    private String authorMeta = "";
    @Nullable
    private String authorUid;   // 원본 평가 작성자. 받기 전에는 null이라 눌러도 아무 일 없음 (장주원)
    private String ratingText = "";
    @Nullable
    private String authorPhotoUrl;
    private String commentText = "";
    private boolean showEmpty = false;
    @StringRes
    private int statusRes = 0;   // 0이면 안내 없음

    // 원본 평가 카드 내용 (화면에 보일 글자 그대로)
    public void setReview(@NonNull String authorName, @NonNull String avatarText, @Nullable String authorMeta,
                          @NonNull String ratingText, @NonNull String commentText) {
        int before = getItemCount();
        this.hasReview = true;
        this.authorName = authorName;
        this.avatarText = avatarText;
        this.authorMeta = authorMeta == null ? "" : authorMeta;
        this.ratingText = ratingText;
        this.commentText = commentText;
        notifyHeaderChanged(before);
    }

    // 원본 평가 작성자의 프로필 사진 주소 (없으면 이니셜) (장주원)
    public void setAuthorPhoto(@Nullable String authorPhotoUrl) {
        int before = getItemCount();
        this.authorPhotoUrl = authorPhotoUrl;
        notifyHeaderChanged(before);
    }

    // 원본 평가 작성자 UID: 카드의 작성자를 누르면 그 사람 프로필로 (장주원)
    public void setAuthorUid(@Nullable String authorUid) {
        int before = getItemCount();
        this.authorUid = authorUid;
        notifyHeaderChanged(before);
    }

    // 댓글이 하나도 없을 때 "아직 댓글이 없어요"
    public void setShowEmpty(boolean showEmpty) {
        int before = getItemCount();
        this.showEmpty = showEmpty;
        notifyHeaderChanged(before);
    }

    // 불러오는 중·오류 안내 (0이면 숨김)
    public void setStatus(@StringRes int statusRes) {
        int before = getItemCount();
        this.statusRes = statusRes;
        notifyHeaderChanged(before);
    }

    private void notifyHeaderChanged(int before) {
        int after = getItemCount();
        if (before == 0 && after == 1) {
            notifyItemInserted(0);
        } else if (before == 1 && after == 0) {
            notifyItemRemoved(0);
        } else if (after == 1) {
            notifyItemChanged(0);
        }
    }

    @Override
    public int getItemCount() {
        return hasReview || showEmpty || statusRes != 0 ? 1 : 0;
    }

    @NonNull
    @Override
    public HeaderViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemCommentHeaderBinding binding = ItemCommentHeaderBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new HeaderViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull HeaderViewHolder holder, int position) {
        ItemCommentHeaderBinding b = holder.binding;
        int reviewVisibility = hasReview ? View.VISIBLE : View.GONE;
        b.commentsOriginalReview.setVisibility(reviewVisibility);
        b.commentsOriginalDivider.setVisibility(reviewVisibility);
        b.commentsOriginalAuthor.authorName.setText(authorName);
        b.commentsOriginalAuthor.authorAvatar.setText(avatarText);
        AuthorViews.showPhoto(b.commentsOriginalAuthor, hasReview ? authorPhotoUrl : null);
        b.commentsOriginalAuthor.authorMeta.setText(authorMeta);
        ProfileLinks.bind(b.commentsOriginalAuthor.authorLink, hasReview ? authorUid : null);
        b.commentsOriginalRating.setText(ratingText);
        b.commentsOriginalComment.setText(commentText);

        // 상태 안내가 있으면 빈 목록 안내보다 먼저 보여 준다.
        b.commentsEmpty.setVisibility(showEmpty && statusRes == 0 ? View.VISIBLE : View.GONE);
        if (statusRes != 0) {
            b.commentsStatus.setText(statusRes);
            b.commentsStatus.setVisibility(View.VISIBLE);
        } else {
            b.commentsStatus.setVisibility(View.GONE);
        }
    }

    static class HeaderViewHolder extends RecyclerView.ViewHolder {
        final ItemCommentHeaderBinding binding;

        HeaderViewHolder(@NonNull ItemCommentHeaderBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
