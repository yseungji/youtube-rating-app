package com.example.viewit.ui.profile;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.example.viewit.R;
import com.example.viewit.data.model.SubscribedChannel;
import com.example.viewit.databinding.ItemSubscribedChannelBinding;

import java.util.ArrayList;
import java.util.List;

// 프로필 "구독 채널" 탭 목록 (8.2). 한 줄 = 채널 사진 + 이름, 누르면 onChannelClick
public class SubscribedChannelAdapter extends RecyclerView.Adapter<SubscribedChannelAdapter.ViewHolder> {

    public interface OnChannelClickListener {
        void onChannelClick(SubscribedChannel channel);
    }

    private final List<SubscribedChannel> channels = new ArrayList<>();
    private final OnChannelClickListener listener;

    public SubscribedChannelAdapter(OnChannelClickListener listener) {
        this.listener = listener;
    }

    public void setChannels(List<SubscribedChannel> newChannels) {
        channels.clear();
        channels.addAll(newChannels);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemSubscribedChannelBinding binding = ItemSubscribedChannelBinding.inflate(
            LayoutInflater.from(parent.getContext()), parent, false);
        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SubscribedChannel channel = channels.get(position);
        holder.binding.channelTitle.setText(channel.getTitle());
        Glide.with(holder.binding.channelThumbnail)
            .load(channel.getThumbnailUrl())
            .placeholder(R.drawable.avatar_default)
            .error(R.drawable.avatar_default)
            .circleCrop()
            .into(holder.binding.channelThumbnail);
        holder.binding.getRoot().setOnClickListener(v -> listener.onChannelClick(channel));
    }

    @Override
    public int getItemCount() {
        return channels.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ItemSubscribedChannelBinding binding;

        ViewHolder(@NonNull ItemSubscribedChannelBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
