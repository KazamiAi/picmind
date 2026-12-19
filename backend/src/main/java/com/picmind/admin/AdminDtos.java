package com.picmind.admin;

import com.picmind.ai.ReviewFeedback;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;
import java.util.List;

public final class AdminDtos {
    private AdminDtos() { }

    public record AdminImage(long id, long userId, String nickname, String userAvatar, String title,
                             String userDescription, String aiProvider, String url, int width, int height,
                             List<String> aiTags, String aiDescription, int status, String failureReason,
                             int likeCount, int commentCount, LocalDateTime createTime, boolean publishRequested,
                             boolean generateAiDescription, String aiGuidance, String contentRating, int version,
                             Integer aiStatus, String aiFailureReason, ReviewFeedback aiReviewFeedback,
                             String manualReviewDecision, String manualReviewReason, LocalDateTime manualReviewTime,
                             ReviewFeedback reviewFeedback, String reviewSource, boolean restrictedSubmission) { }

    public record ReviewInput(@NotBlank @Pattern(regexp = "APPROVE|REJECT") String decision,
                              @NotBlank @Pattern(regexp = "GENERAL|RESTRICTED") String contentRating,
                              @NotBlank @Size(max = 1000) String reason, @NotNull @Min(0) Integer version) { }
}
