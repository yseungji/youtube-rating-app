package com.example.viewit.ui.moderation;

import android.app.Dialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.viewit.R;
import com.example.viewit.data.ModerationRepository;
import com.example.viewit.databinding.FragmentModerationOptionsBinding;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

// 피드·영상 상세·댓글 우측 상단 ⋮ 버튼을 눌렀을 때 표시되는 인스타그램 스타일 바텀시트 (5.5).
// - 이 게시물이 표시되는 이유
// - 관심 없음 (숨김 처리)
// - 신고 (빨간색 강조 → ReportActivity 이동)
public class ModerationOptionsBottomSheetFragment extends BottomSheetDialogFragment {

    private static final String TAG = "ModerationOptionsSheet";

    public static final String REQUEST_KEY = "moderation_options_result";
    public static final String RESULT_ACTION = "moderation.action";
    public static final String RESULT_TARGET_TYPE = "moderation.targetType";
    public static final String RESULT_RATING_ID = "moderation.ratingId";
    public static final String RESULT_COMMENT_ID = "moderation.commentId";

    public static final String ACTION_WHY = "why";
    public static final String ACTION_NOT_INTERESTED = "not_interested";

    private static final String ARG_TARGET_TYPE = "arg.targetType";
    private static final String ARG_RATING_ID = "arg.ratingId";
    private static final String ARG_COMMENT_ID = "arg.commentId";
    private static final String ARG_VIDEO_ID = "arg.videoId";
    private static final String ARG_AUTHOR_UID = "arg.authorUid";

    private FragmentModerationOptionsBinding binding;
    private final ModerationRepository moderationRepository = new ModerationRepository();

    private String targetType = ModerationRepository.TARGET_RATING;
    private String ratingId = "";
    private String commentId = "";
    private String videoId = "";
    private String authorUid = "";

    public static ModerationOptionsBottomSheetFragment forReview(@NonNull String ratingId,
                                                                 @Nullable String videoId,
                                                                 @NonNull String authorUid) {
        ModerationOptionsBottomSheetFragment fragment = new ModerationOptionsBottomSheetFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TARGET_TYPE, ModerationRepository.TARGET_RATING);
        args.putString(ARG_RATING_ID, ratingId);
        args.putString(ARG_VIDEO_ID, videoId != null ? videoId : "");
        args.putString(ARG_AUTHOR_UID, authorUid);
        fragment.setArguments(args);
        return fragment;
    }

    public static ModerationOptionsBottomSheetFragment forComment(@NonNull String ratingId,
                                                                  @NonNull String commentId,
                                                                  @NonNull String authorUid) {
        ModerationOptionsBottomSheetFragment fragment = new ModerationOptionsBottomSheetFragment();
        Bundle args = new Bundle();
        args.putString(ARG_TARGET_TYPE, ModerationRepository.TARGET_COMMENT);
        args.putString(ARG_RATING_ID, ratingId);
        args.putString(ARG_COMMENT_ID, commentId);
        args.putString(ARG_AUTHOR_UID, authorUid);
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Bundle source = savedInstanceState != null ? savedInstanceState : getArguments();
        if (source != null) {
            targetType = source.getString(ARG_TARGET_TYPE, ModerationRepository.TARGET_RATING);
            ratingId = source.getString(ARG_RATING_ID, "");
            commentId = source.getString(ARG_COMMENT_ID, "");
            videoId = source.getString(ARG_VIDEO_ID, "");
            authorUid = source.getString(ARG_AUTHOR_UID, "");
        }
    }

    @Override
    public void onStart() {
        super.onStart();
        Dialog dialog = getDialog();
        if (dialog != null && dialog.getWindow() != null) {
            dialog.getWindow().setDimAmount(0.5f);
        }
        // BottomSheet 기본 배경을 투명하게 바꿔 bg_share_sheet의 위쪽 둥근 모서리가 보이게 한다.
        View root = getView();
        if (root != null && root.getParent() instanceof View) {
            ((View) root.getParent()).setBackgroundResource(android.R.color.transparent);
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentModerationOptionsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        final boolean isComment = ModerationRepository.TARGET_COMMENT.equals(targetType);
        binding.moderationOptionWhyText.setText(isComment
                ? R.string.moderation_option_why_comment
                : R.string.moderation_option_why_post);

        // 1. 이 게시물(댓글)이 표시되는 이유
        binding.moderationOptionWhy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (getContext() != null) {
                    Toast.makeText(getContext(),
                            isComment
                                    ? R.string.moderation_why_comment_message
                                    : R.string.moderation_why_post_message,
                            Toast.LENGTH_SHORT).show();
                }
                deliverResult(ACTION_WHY);
                dismiss();
            }
        });

        // 2. 관심 없음 (숨김 처리)
        binding.moderationOptionNotInterested.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (isComment) {
                    if (!TextUtils.isEmpty(ratingId) && !TextUtils.isEmpty(commentId)) {
                        moderationRepository.hideComment(ratingId, commentId, authorUid)
                                .addOnFailureListener(error -> Log.w(TAG, "댓글 숨김 저장 실패", error));
                    }
                } else {
                    if (!TextUtils.isEmpty(ratingId)) {
                        moderationRepository.hideRating(ratingId, videoId, authorUid)
                                .addOnFailureListener(error -> Log.w(TAG, "리뷰 숨김 저장 실패", error));
                    }
                }
                deliverResult(ACTION_NOT_INTERESTED);
                dismiss();
            }
        });

        // 3. 신고 (빨간색) → 신고 액티비티(ReportActivity)로 이동
        binding.moderationOptionReport.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (getContext() == null) {
                    dismiss();
                    return;
                }
                Intent intent = isComment
                        ? ReportActivity.createCommentIntent(requireContext(), ratingId, commentId, authorUid)
                        : ReportActivity.createReviewIntent(requireContext(), ratingId, videoId, authorUid);
                Log.d(TAG, "신고 액티비티 이동: type=" + targetType);
                startActivity(intent);
                dismiss();
            }
        });
    }

    private void deliverResult(@NonNull String action) {
        Bundle result = new Bundle();
        result.putString(RESULT_ACTION, action);
        result.putString(RESULT_TARGET_TYPE, targetType);
        result.putString(RESULT_RATING_ID, ratingId);
        result.putString(RESULT_COMMENT_ID, commentId);
        getParentFragmentManager().setFragmentResult(REQUEST_KEY, result);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(ARG_TARGET_TYPE, targetType);
        outState.putString(ARG_RATING_ID, ratingId);
        outState.putString(ARG_COMMENT_ID, commentId);
        outState.putString(ARG_VIDEO_ID, videoId);
        outState.putString(ARG_AUTHOR_UID, authorUid);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
