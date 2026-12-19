package com.picmind.entity;

import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import java.time.LocalDateTime;

@TableName("image_info")
public class ImageInfo extends BaseEntity {
    private Long userId;
    private String publicationId;
    private Integer publicationPosition = 0;
    private String title;
    private String userDescription;
    private String aiProvider;
    private String contentRating = "GENERAL";
    private Boolean restrictedSubmission = false;
    private Boolean publishRequested = true;
    private Boolean generateAiDescription = true;
    private String aiGuidance = "";
    private Boolean aiPreviewAdopted = false;
    private String url;
    private String storageKey;
    private String contentType;
    private Integer width;
    private Integer height;
    private String aiTags;
    private String aiDescription;
    private Integer status;
    private String analysisToken;
    private String failureReason;
    private String reviewFeedback = "";
    private String manualReviewDecision = "";
    private String manualReviewReason = "";
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime manualReviewTime;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer aiReviewStatus;
    private String aiReviewReason = "";
    private String aiReviewFeedback = "";
    private Integer likeCount;
    private Integer commentCount;
    @Version
    private Integer version;
    @TableLogic
    private Integer deleted;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getPublicationId() { return publicationId; }
    public void setPublicationId(String publicationId) { this.publicationId = publicationId; }
    public Integer getPublicationPosition() { return publicationPosition; }
    public void setPublicationPosition(Integer publicationPosition) { this.publicationPosition = publicationPosition; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getUserDescription() { return userDescription; }
    public void setUserDescription(String userDescription) { this.userDescription = userDescription; }
    public String getAiProvider() { return aiProvider; }
    public void setAiProvider(String aiProvider) { this.aiProvider = aiProvider; }
    public String getContentRating() { return contentRating; }
    public void setContentRating(String contentRating) { this.contentRating = contentRating; }
    public Boolean getRestrictedSubmission() { return restrictedSubmission; }
    public void setRestrictedSubmission(Boolean restrictedSubmission) { this.restrictedSubmission = restrictedSubmission; }
    public Boolean getPublishRequested() { return publishRequested; }
    public void setPublishRequested(Boolean publishRequested) { this.publishRequested = publishRequested; }
    public Boolean getGenerateAiDescription() { return generateAiDescription; }
    public void setGenerateAiDescription(Boolean generateAiDescription) { this.generateAiDescription = generateAiDescription; }
    public String getAiGuidance() { return aiGuidance; }
    public void setAiGuidance(String aiGuidance) { this.aiGuidance = aiGuidance; }
    public Boolean getAiPreviewAdopted() { return aiPreviewAdopted; }
    public void setAiPreviewAdopted(Boolean aiPreviewAdopted) { this.aiPreviewAdopted = aiPreviewAdopted; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getStorageKey() { return storageKey; }
    public void setStorageKey(String storageKey) { this.storageKey = storageKey; }
    public String getContentType() { return contentType; }
    public void setContentType(String contentType) { this.contentType = contentType; }
    public Integer getWidth() { return width; }
    public void setWidth(Integer width) { this.width = width; }
    public Integer getHeight() { return height; }
    public void setHeight(Integer height) { this.height = height; }
    public String getAiTags() { return aiTags; }
    public void setAiTags(String aiTags) { this.aiTags = aiTags; }
    public String getAiDescription() { return aiDescription; }
    public void setAiDescription(String aiDescription) { this.aiDescription = aiDescription; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getAnalysisToken() { return analysisToken; }
    public void setAnalysisToken(String analysisToken) { this.analysisToken = analysisToken; }
    public String getFailureReason() { return failureReason; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
    public String getReviewFeedback() { return reviewFeedback; }
    public void setReviewFeedback(String reviewFeedback) { this.reviewFeedback = reviewFeedback; }
    public String getManualReviewDecision() { return manualReviewDecision; }
    public void setManualReviewDecision(String manualReviewDecision) { this.manualReviewDecision = manualReviewDecision; }
    public String getManualReviewReason() { return manualReviewReason; }
    public void setManualReviewReason(String manualReviewReason) { this.manualReviewReason = manualReviewReason; }
    public LocalDateTime getManualReviewTime() { return manualReviewTime; }
    public void setManualReviewTime(LocalDateTime manualReviewTime) { this.manualReviewTime = manualReviewTime; }
    public Integer getAiReviewStatus() { return aiReviewStatus; }
    public void setAiReviewStatus(Integer aiReviewStatus) { this.aiReviewStatus = aiReviewStatus; }
    public String getAiReviewReason() { return aiReviewReason; }
    public void setAiReviewReason(String aiReviewReason) { this.aiReviewReason = aiReviewReason; }
    public String getAiReviewFeedback() { return aiReviewFeedback; }
    public void setAiReviewFeedback(String aiReviewFeedback) { this.aiReviewFeedback = aiReviewFeedback; }
    public Integer getLikeCount() { return likeCount; }
    public void setLikeCount(Integer likeCount) { this.likeCount = likeCount; }
    public Integer getCommentCount() { return commentCount; }
    public void setCommentCount(Integer commentCount) { this.commentCount = commentCount; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public Integer getDeleted() { return deleted; }
    public void setDeleted(Integer deleted) { this.deleted = deleted; }
}
