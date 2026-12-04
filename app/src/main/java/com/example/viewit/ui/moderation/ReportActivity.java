package com.example.viewit.ui.moderation;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.viewit.R;
import com.example.viewit.data.ModerationRepository;
import com.example.viewit.databinding.ActivityReportBinding;
import com.google.android.gms.tasks.Task;

// 인스타그램 스타일 신고 사유 선택 액티비티 (5.5).
// 신고 사유를 선택하고 접수하면 Firestore reports 컬렉션에 저장하며, 옵션에 따라 해당 콘텐츠를 숨김 처리한다.
public class ReportActivity extends AppCompatActivity {

    private static final String TAG = "ReportActivity";

    public static final String EXTRA_TARGET_TYPE = "report.targetType";
    public static final String EXTRA_RATING_ID = "report.ratingId";
    public static final String EXTRA_COMMENT_ID = "report.commentId";
    public static final String EXTRA_VIDEO_ID = "report.videoId";
    public static final String EXTRA_TARGET_AUTHOR_ID = "report.targetAuthorId";

    private ActivityReportBinding binding;
    private final ModerationRepository moderationRepository = new ModerationRepository();

    private String targetType = ModerationRepository.TARGET_RATING;
    private String ratingId = "";
    private String commentId = "";
    private String videoId = "";
    private String targetAuthorId = "";
    private boolean submitting;

    @NonNull
    public static Intent createReviewIntent(@NonNull Context context,
                                            @NonNull String ratingId,
                                            @Nullable String videoId,
                                            @NonNull String targetAuthorId) {
        Intent intent = new Intent(context, ReportActivity.class);
        intent.putExtra(EXTRA_TARGET_TYPE, ModerationRepository.TARGET_RATING);
        intent.putExtra(EXTRA_RATING_ID, ratingId);
        intent.putExtra(EXTRA_VIDEO_ID, videoId != null ? videoId : "");
        intent.putExtra(EXTRA_TARGET_AUTHOR_ID, targetAuthorId);
        return intent;
    }

    @NonNull
    public static Intent createCommentIntent(@NonNull Context context,
                                             @NonNull String ratingId,
                                             @NonNull String commentId,
                                             @NonNull String targetAuthorId) {
        Intent intent = new Intent(context, ReportActivity.class);
        intent.putExtra(EXTRA_TARGET_TYPE, ModerationRepository.TARGET_COMMENT);
        intent.putExtra(EXTRA_RATING_ID, ratingId);
        intent.putExtra(EXTRA_COMMENT_ID, commentId);
        intent.putExtra(EXTRA_TARGET_AUTHOR_ID, targetAuthorId);
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);

        binding = ActivityReportBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applyWindowInsets();
        readIntentExtras();

        if (TextUtils.isEmpty(ratingId) || TextUtils.isEmpty(targetAuthorId)
                || (isComment() && TextUtils.isEmpty(commentId))) {
            Log.e(TAG, "신고 대상 정보 누락으로 종료");
            Toast.makeText(this, R.string.report_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        setupViews();
    }

    private void applyWindowInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.reportRoot, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            return insets;
        });
    }

    private void readIntentExtras() {
        Intent intent = getIntent();
        if (intent == null) {
            return;
        }
        String extraType = intent.getStringExtra(EXTRA_TARGET_TYPE);
        targetType = ModerationRepository.TARGET_COMMENT.equals(extraType)
                ? ModerationRepository.TARGET_COMMENT
                : ModerationRepository.TARGET_RATING;
        ratingId = safeExtra(intent.getStringExtra(EXTRA_RATING_ID));
        commentId = safeExtra(intent.getStringExtra(EXTRA_COMMENT_ID));
        videoId = safeExtra(intent.getStringExtra(EXTRA_VIDEO_ID));
        targetAuthorId = safeExtra(intent.getStringExtra(EXTRA_TARGET_AUTHOR_ID));
    }

    private void setupViews() {
        boolean comment = isComment();
        binding.reportQuestion.setText(comment
                ? R.string.report_question_comment
                : R.string.report_question_post);
        binding.reportAlsoHide.setText(comment
                ? R.string.report_also_hide_comment
                : R.string.report_also_hide_post);

        binding.reportBack.getRoot().setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });

        binding.reportReasonGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(@NonNull RadioGroup group, int checkedId) {
                if (!submitting) {
                    binding.reportSubmitButton.setEnabled(checkedId != View.NO_ID);
                }
            }
        });

        binding.reportSubmitButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitReport();
            }
        });
    }

    private void submitReport() {
        if (submitting) {
            return;
        }
        String reason = resolveSelectedReason(binding.reportReasonGroup.getCheckedRadioButtonId());
        if (reason == null) {
            Toast.makeText(this, R.string.report_select_reason_required, Toast.LENGTH_SHORT).show();
            return;
        }

        String detail = binding.reportDetailInput.getText() == null
                ? ""
                : binding.reportDetailInput.getText().toString().trim();
        final boolean alsoHide = binding.reportAlsoHide.isChecked();

        submitting = true;
        binding.reportSubmitButton.setEnabled(false);
        binding.reportSubmitButton.setText(R.string.report_submitting);

        Task<ModerationRepository.ReportOutcome> task = isComment()
                ? moderationRepository.reportComment(ratingId, commentId, targetAuthorId, reason, detail)
                : moderationRepository.reportRating(ratingId, videoId, targetAuthorId, reason, detail);

        task.addOnSuccessListener(outcome -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            if (alsoHide) {
                if (isComment()) {
                    moderationRepository.hideComment(ratingId, commentId, targetAuthorId)
                            .addOnFailureListener(e -> Log.w(TAG, "신고 후 댓글 숨김 저장 실패", e));
                } else {
                    moderationRepository.hideRating(ratingId, videoId, targetAuthorId)
                            .addOnFailureListener(e -> Log.w(TAG, "신고 후 리뷰 숨김 저장 실패", e));
                }
            }
            Toast.makeText(this,
                    outcome == ModerationRepository.ReportOutcome.ALREADY_REPORTED
                            ? R.string.report_already_submitted
                            : R.string.report_success,
                    Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
        }).addOnFailureListener(error -> {
            submitting = false;
            if (isFinishing() || isDestroyed()) {
                return;
            }
            Log.e(TAG, "신고 접수 실패: type=" + targetType, error);
            binding.reportSubmitButton.setText(R.string.report_submit);
            binding.reportSubmitButton.setEnabled(
                    binding.reportReasonGroup.getCheckedRadioButtonId() != View.NO_ID);
            Toast.makeText(this, R.string.report_failed, Toast.LENGTH_SHORT).show();
        });
    }

    @Nullable
    private String resolveSelectedReason(int checkedId) {
        if (checkedId == R.id.report_reason_spam) {
            return ModerationRepository.REASON_SPAM;
        }
        if (checkedId == R.id.report_reason_abusive) {
            return ModerationRepository.REASON_ABUSIVE;
        }
        if (checkedId == R.id.report_reason_spoiler) {
            return ModerationRepository.REASON_SPOILER;
        }
        if (checkedId == R.id.report_reason_inappropriate) {
            return ModerationRepository.REASON_INAPPROPRIATE;
        }
        if (checkedId == R.id.report_reason_other) {
            return ModerationRepository.REASON_OTHER;
        }
        return null;
    }

    private boolean isComment() {
        return ModerationRepository.TARGET_COMMENT.equals(targetType);
    }

    @NonNull
    private static String safeExtra(@Nullable String value) {
        return value == null ? "" : value.trim();
    }
}
