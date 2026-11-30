package com.example.viewit.data.youtube;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 영상 상세에서 YouTube에서 바로 받는 값 (조회수, 업로더가 쓴 #해시태그).
// 조회수는 계속 바뀌어서 Firestore videos에 저장하지 않는다.
public final class VideoExtras {

    public static final long UNKNOWN = -1;
    public static final int MAX_HASHTAGS = 3;   // YouTube처럼 앞에서 3개만

    // #뒤에 글자·숫자·밑줄 (한글 포함)
    private static final Pattern HASHTAG = Pattern.compile("#([\\p{L}\\p{N}_]+)");

    private final long viewCount;
    private final List<String> hashtags;

    VideoExtras(long viewCount, @NonNull List<String> hashtags) {
        this.viewCount = viewCount;
        this.hashtags = Collections.unmodifiableList(new ArrayList<>(hashtags));
    }

    // 조회수. 업로더가 숨겼으면 UNKNOWN
    public long getViewCount() {
        return viewCount;
    }

    // "#" 붙은 해시태그, 최대 MAX_HASHTAGS개 (없으면 빈 목록)
    @NonNull
    public List<String> getHashtags() {
        return hashtags;
    }

    // 제목 → 설명 순서로 #단어를 찾아 겹치지 않게 앞에서부터 고른다
    @NonNull
    static List<String> parseHashtags(String title, String description) {
        return parseHashtags(title, description, MAX_HASHTAGS);
    }

    // max개까지 (프로필 성향 탭의 선호 태그는 영상마다 더 많이 본다)
    @NonNull
    static List<String> parseHashtags(String title, String description, int max) {
        Set<String> found = new LinkedHashSet<>();
        for (String text : new String[]{title, description}) {
            if (text == null) {
                continue;
            }
            Matcher m = HASHTAG.matcher(text);
            while (m.find() && found.size() < max) {
                found.add("#" + m.group(1));
            }
        }
        return new ArrayList<>(found);
    }
}
