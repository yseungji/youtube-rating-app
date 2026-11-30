package com.example.viewit.ui.profile;

import static com.example.viewit.ui.profile.ProfileListFragment.TYPE_HISTORY;
import static com.example.viewit.ui.profile.ProfileListFragment.TYPE_WATCH_LATER;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// 프로필 탭 화면 (2026-11-29).
// 내 프로필: 평가 · 보관함 · 최근 본 영상 · 성향
// 다른 사람 프로필: 평가 · 구독 채널 · 성향 (보관함·최근 본 영상은 본인만 본다)
public class ProfilePagerAdapter extends FragmentStateAdapter {
    public static final String TYPE_RATINGS = "ratings";
    public static final String TYPE_SUBSCRIPTIONS = "subscriptions";
    public static final String TYPE_TASTE = "taste";

    private final String uid;
    private final boolean isMine;
    private final List<String> tabs = new ArrayList<>();

    public ProfilePagerAdapter(@NonNull Fragment fragment, String uid, boolean isMine){
        super(fragment); //탭 화면을 ProfileFragment 자식으로 관리
        this.uid = uid;
        this.isMine = isMine;
        if (isMine) {
            tabs.addAll(Arrays.asList(TYPE_RATINGS, TYPE_WATCH_LATER, TYPE_HISTORY, TYPE_TASTE));
        } else {
            tabs.addAll(Arrays.asList(TYPE_RATINGS, TYPE_SUBSCRIPTIONS, TYPE_TASTE));
        }
    }

    public String getTabType(int position) {
        return tabs.get(position);
    }

    @NonNull
    @Override
    public Fragment createFragment(int position) {
        String type = tabs.get(position);
        if (TYPE_RATINGS.equals(type))
            return ProfileRatingsFragment.newInstance(uid, !isMine);
        if (TYPE_SUBSCRIPTIONS.equals(type))
            return ProfileSubscriptionsFragment.newInstance(uid);
        if (TYPE_TASTE.equals(type))
            return ProfileTasteFragment.newInstance(uid);
        return ProfileListFragment.newInstance(type, null);   // 보관함·최근 본 영상 (내 것만)
    }

    @Override
    public int getItemCount() {
        return tabs.size();
    }

    // 탭이 늘거나 줄어도 같은 종류의 탭 화면은 그대로 두도록 종류마다 고정 ID를 준다
    @Override
    public long getItemId(int position) {
        return idOf(tabs.get(position));
    }

    @Override
    public boolean containsItem(long itemId) {
        for (String type : tabs) {
            if (idOf(type) == itemId) return true;
        }
        return false;
    }

    private static long idOf(String type) {
        if (TYPE_RATINGS.equals(type)) return 0;
        if (TYPE_WATCH_LATER.equals(type)) return 1;
        if (TYPE_HISTORY.equals(type)) return 2;
        if (TYPE_SUBSCRIPTIONS.equals(type)) return 3;
        return 4;
    }
}
