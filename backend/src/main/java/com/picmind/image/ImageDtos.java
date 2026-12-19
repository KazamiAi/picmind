package com.picmind.image;

import com.picmind.ai.ReviewFeedback;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

public final class ImageDtos {
    private ImageDtos() { }

    public record ImageView(long id, long userId, String nickname, String userAvatar, String title, String userDescription,
                            String aiProvider, String url, int width, int height,
                            List<String> aiTags, String aiDescription, int status, String failureReason,
                            int likeCount, int commentCount, boolean liked, LocalDateTime createTime,
                            boolean publishRequested, boolean generateAiDescription, String aiGuidance,
                            boolean aiPreviewAdopted, ReviewFeedback reviewFeedback, String contentRating,
                            String reviewSource, String manualReviewReason, boolean restrictedSubmission,
                            String publicationId, int publicationIndex, int publicationSize) {
        public ImageView(long id, long userId, String nickname, String userAvatar, String title, String userDescription,
                         String aiProvider, String url, int width, int height,
                         List<String> aiTags, String aiDescription, int status, String failureReason,
                         int likeCount, int commentCount, boolean liked, LocalDateTime createTime,
                         boolean publishRequested, boolean generateAiDescription, String aiGuidance,
                         boolean aiPreviewAdopted, ReviewFeedback reviewFeedback, String contentRating,
                         String reviewSource, String manualReviewReason, boolean restrictedSubmission) {
            this(id, userId, nickname, userAvatar, title, userDescription, aiProvider, url, width, height,
                    aiTags, aiDescription, status, failureReason, likeCount, commentCount, liked, createTime,
                    publishRequested, generateAiDescription, aiGuidance, aiPreviewAdopted, reviewFeedback,
                    contentRating, reviewSource, manualReviewReason, restrictedSubmission, null, 0, 1);
        }
        public ImageView(long id, long userId, String nickname, String userAvatar, String title, String userDescription,
                         String aiProvider, String url, int width, int height,
                         List<String> aiTags, String aiDescription, int status, String failureReason,
                         int likeCount, int commentCount, boolean liked, LocalDateTime createTime,
                         boolean publishRequested, boolean generateAiDescription, String aiGuidance,
                         boolean aiPreviewAdopted, ReviewFeedback reviewFeedback, String contentRating,
                         String reviewSource, String manualReviewReason) {
            this(id, userId, nickname, userAvatar, title, userDescription, aiProvider, url, width, height,
                    aiTags, aiDescription, status, failureReason, likeCount, commentCount, liked, createTime,
                    publishRequested, generateAiDescription, aiGuidance, aiPreviewAdopted, reviewFeedback,
                    contentRating, reviewSource, manualReviewReason, false);
        }
        public ImageView(long id, long userId, String nickname, String userAvatar, String title, String userDescription,
                         String aiProvider, String url, int width, int height,
                         List<String> aiTags, String aiDescription, int status, String failureReason,
                         int likeCount, int commentCount, boolean liked, LocalDateTime createTime,
                         boolean publishRequested, boolean generateAiDescription, String aiGuidance,
                         boolean aiPreviewAdopted, ReviewFeedback reviewFeedback, String contentRating) {
            this(id, userId, nickname, userAvatar, title, userDescription, aiProvider, url, width, height,
                    aiTags, aiDescription, status, failureReason, likeCount, commentCount, liked, createTime,
                    publishRequested, generateAiDescription, aiGuidance, aiPreviewAdopted, reviewFeedback, contentRating, "AI", "", false);
        }
        public ImageView(long id, long userId, String nickname, String userAvatar, String title, String userDescription,
                         String aiProvider, String url, int width, int height,
                         List<String> aiTags, String aiDescription, int status, String failureReason,
                         int likeCount, int commentCount, boolean liked, LocalDateTime createTime,
                         boolean publishRequested, boolean generateAiDescription, String aiGuidance,
                         boolean aiPreviewAdopted, ReviewFeedback reviewFeedback) {
            this(id, userId, nickname, userAvatar, title, userDescription, aiProvider, url, width, height,
                    aiTags, aiDescription, status, failureReason, likeCount, commentCount, liked, createTime,
                    publishRequested, generateAiDescription, aiGuidance, aiPreviewAdopted, reviewFeedback,
                    ContentRating.GENERAL, "AI", "", false);
        }
    }

    public record PageView<T>(List<T> records, long total, long page, long size) { }
    public record BatchImageInput(@NotNull Boolean generateAiDescription, @Size(max = 300) String aiGuidance,
                                  @Size(max = 36) String aiPreviewToken) { }
    public record BatchUploadInput(@NotBlank @Size(max = 80) String title, @Size(max = 2000) String description,
                                   @NotBlank String disposition, boolean restrictedSubmission,
                                   @NotNull @Size(min = 1, max = 5) List<@NotNull @Valid BatchImageInput> images) { }
    public record BatchUploadView(String publicationId, List<ImageView> images) { }
    public record PublicationDraftInput(@NotNull Long id, @NotNull @Valid DraftInput content) { }
    public record PublicationPublishInput(@NotNull @Size(min = 1, max = 5)
                                          List<@NotNull @Valid PublicationDraftInput> images) { }
    public record TextInput(@NotBlank @Size(max = 80) String title, @Size(max = 2000) String description) { }
    public record DraftInput(@NotBlank @Size(max = 80) String title, @Size(max = 2000) String description,
                             @NotNull Boolean generateAiDescription, @Size(max = 300) String aiGuidance,
                             @Size(max = 36) String aiPreviewToken, Boolean discardAiPreview, boolean restrictedSubmission) {
        public DraftInput(String title, String description, Boolean generateAiDescription, String aiGuidance,
                          String aiPreviewToken, Boolean discardAiPreview) {
            this(title, description, generateAiDescription, aiGuidance, aiPreviewToken, discardAiPreview, false);
        }
        public DraftInput(String title, String description, Boolean generateAiDescription, String aiGuidance) {
            this(title, description, generateAiDescription, aiGuidance, null, false, false);
        }
        public DraftInput(String title, String description, Boolean generateAiDescription, String aiGuidance, String aiPreviewToken) {
            this(title, description, generateAiDescription, aiGuidance, aiPreviewToken, false, false);
        }
    }
    public record PreviewInput(@Size(max = 300) String aiGuidance, boolean restrictedSubmission) {
        public PreviewInput(String aiGuidance) { this(aiGuidance, false); }
    }
    public record PreviewView(String token, boolean safe, String aiDescription, List<String> aiTags,
                              String aiProvider, String reason, Instant expiresAt, ReviewFeedback reviewFeedback,
                              String contentRating, boolean reviewRequired) {
        public PreviewView(String token, boolean safe, String aiDescription, List<String> aiTags,
                           String aiProvider, String reason, Instant expiresAt, ReviewFeedback reviewFeedback) {
            this(token, safe, aiDescription, aiTags, aiProvider, reason, expiresAt, reviewFeedback, ContentRating.GENERAL, false);
        }
        public PreviewView(String token, boolean safe, String aiDescription, List<String> aiTags,
                           String aiProvider, String reason, Instant expiresAt) {
            this(token, safe, aiDescription, aiTags, aiProvider, reason, expiresAt, null, ContentRating.GENERAL, false);
        }
    }
}
