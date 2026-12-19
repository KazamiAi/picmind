package com.picmind.ai;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.picmind.entity.ImageInfo;
import com.picmind.event.ImageChanged;
import com.picmind.image.ImageStatus;
import com.picmind.mapper.ImageMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class AnalysisResultService {
    private final ImageMapper images;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;

    public AnalysisResultService(ImageMapper images, ObjectMapper json, ApplicationEventPublisher events) {
        this.images = images;
        this.json = json;
        this.events = events;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(long id, String token, VisionResult result) throws JsonProcessingException {
        ImageInfo pending = images.selectById(id);
        if (pending == null) return;
        result = VisionClient.applyPublicationMode(result, Boolean.TRUE.equals(pending.getRestrictedSubmission()));
        boolean validRating = "GENERAL".equals(result.contentRating()) || "RESTRICTED".equals(result.contentRating());
        boolean approved = result.safe() && !result.reviewRequired() && validRating;
        boolean needsReview = result.reviewRequired() || (result.safe() && !validRating);
        String reason = needsReview && (result.reason() == null || result.reason().isBlank())
                ? "图片分级尚不能确认，需要复核后才能发布" : result.reason();
        update(id, token, approved ? ImageStatus.COMPLETED
                        : needsReview ? ImageStatus.REVIEW_REQUIRED : ImageStatus.REJECTED,
                approved ? json.writeValueAsString(result.tags()) : "[]", approved ? result.description() : "",
                ReviewFeedback.bounded(reason, 200), result.provider(), approved ? ""
                        : json.writeValueAsString(result.reviewFeedback() == null
                            ? ReviewFeedback.legacy(reason) : result.reviewFeedback()),
                approved && "RESTRICTED".equals(result.contentRating()) ? "RESTRICTED" : "GENERAL");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(long id, String token) {
        update(id, token, ImageStatus.FAILED, "[\"待识别\"]", "", "图片审核暂不可用，请稍后重试", "", "", "GENERAL");
    }

    private void update(long id, String token, int status, String tags, String description, String reason, String provider,
                        String reviewFeedback, String contentRating) {
        ImageInfo image = images.selectById(id);
        if (image == null || !Boolean.TRUE.equals(image.getPublishRequested())) {
            return;
        }
        // The attempt token prevents a slow response from overwriting a newer retry or a recovered job.
        int updated = images.update(Wrappers.<ImageInfo>lambdaUpdate().eq(ImageInfo::getId, id)
                .eq(ImageInfo::getPublishRequested, true)
                .eq(ImageInfo::getAnalysisToken, token).eq(ImageInfo::getStatus, ImageStatus.PROCESSING)
                .set(ImageInfo::getStatus, status).set(ImageInfo::getAiTags, tags)
                .set(ImageInfo::getAiDescription, Boolean.TRUE.equals(image.getGenerateAiDescription()) ? description : "")
                .set(ImageInfo::getFailureReason, reason)
                .set(ImageInfo::getReviewFeedback, reviewFeedback)
                .set(ImageInfo::getContentRating, contentRating)
                .set(ImageInfo::getAiReviewStatus, status)
                .set(ImageInfo::getAiReviewReason, reason)
                .set(ImageInfo::getAiReviewFeedback, reviewFeedback)
                .set(ImageInfo::getManualReviewDecision, "")
                .set(ImageInfo::getManualReviewReason, "")
                .set(ImageInfo::getManualReviewTime, null)
                .set(ImageInfo::getAiProvider, provider == null ? "" : provider)
                .set(ImageInfo::getUpdateTime, LocalDateTime.now()).setSql("version = version + 1"));
        if (updated == 1) {
            events.publishEvent(new ImageChanged("image.visibility", id, image.getUserId()));
            events.publishEvent(new ImageChanged("image.analysis", id, image.getUserId()));
            if (status == ImageStatus.COMPLETED) {
                events.publishEvent(new ImageChanged("image.published", id, null));
            }
        }
    }
}
