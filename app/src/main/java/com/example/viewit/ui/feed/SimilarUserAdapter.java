package com.example.viewit.ui.feed;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.viewit.R;
import com.example.viewit.data.model.SimilarUser;
import com.example.viewit.databinding.ItemSimilarUserBinding;
import com.example.viewit.ui.profile.FollowButtonStyle;

import java.util.ArrayList;
import java.util.List;

// "나와 취향이 비슷한 사람" 카드 안에서 가로로 넘기는 사람 목록. 한 명은 item_similar_user.xml
class SimilarUserAdapter extends RecyclerView.Adapter<SimilarUserAdapter.Holder> {

    interface Listener {
        void onUserClick(@NonNull SimilarUser user);     // 카드 → 그 사람 프로필

        void onFollowClick(@NonNull SimilarUser user);   // 버튼 → 팔로우/언팔로우
    }

    private final List<SimilarUser> users = new ArrayList<>();
    private final Listener listener;

    SimilarUserAdapter(@NonNull Listener listener) {
        this.listener = listener;
    }

    void setUsers(@NonNull List<SimilarUser> newUsers) {
        users.clear();
        users.addAll(newUsers);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemSimilarUserBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        SimilarUser user = users.get(position);
        ItemSimilarUserBinding b = holder.binding;
        b.similarName.setText(TextUtils.isEmpty(user.getDisplayName()) ? user.getUsername() : user.getDisplayName());
        boolean hasUsername = !TextUtils.isEmpty(user.getUsername());
        b.similarUsername.setVisibility(hasUsername ? View.VISIBLE : View.GONE);
        if (hasUsername) {
            b.similarUsername.setText(b.getRoot().getContext().getString(R.string.feed_similar_username, user.getUsername()));
        }
        b.similarMatch.setText(b.getRoot().getContext().getString(R.string.feed_similar_match, user.getMatchPercent()));
        b.similarCommon.setText(b.getRoot().getContext().getString(R.string.feed_similar_common, user.getCommonCount()));
        Glide.with(b.similarAvatar)
            .load(user.getPhotoUrl())
            .placeholder(R.drawable.avatar_default)
            .error(R.drawable.avatar_default)
            .fallback(R.drawable.avatar_default)
            .circleCrop()
            .into(b.similarAvatar);
        FollowButtonStyle.apply(b.similarFollow, user.isFollowedByMe(), R.string.follow);
        b.getRoot().setOnClickListener(v -> listener.onUserClick(user));
        b.similarFollow.setOnClickListener(v -> listener.onFollowClick(user));
    }

    @Override
    public int getItemCount() {
        return users.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemSimilarUserBinding binding;

        Holder(ItemSimilarUserBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
