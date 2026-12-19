package com.picmind.admin;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.picmind.ai.ReviewFeedback;
import com.picmind.common.BusinessException;
import com.picmind.entity.ImageInfo;
import com.picmind.entity.User;
import com.picmind.event.ImageChanged;
import com.picmind.image.ContentRating;
import com.picmind.image.ImageDtos;
import com.picmind.image.ImageStatus;
import com.picmind.mapper.ImageMapper;
import com.picmind.mapper.UserMapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AdminService {
    private final ImageMapper images;
    private final UserMapper users;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public AdminService(ImageMapper images, UserMapper users, ObjectMapper json, JdbcTemplate jdbc,
                        ApplicationEventPublisher events) {
        this.images = images;
        this.users = users;
        this.json = json;
        this.jdbc = jdbc;
        this.events = events;
    }

    public ImageDtos.PageView<AdminDtos.AdminImage> list(long userId, String status, String rating,
                                                       String query, long page, long size) {
        requireAdmin(userId);
        if (page < 1 || page > 10000 || size < 1 || size > 50 || query == null || query.length() > 100) {
            throw BusinessException.badRequest("分页或搜索参数错误");
        }
        var conditions = Wrappers.<ImageInfo>lambdaQuery().eq(ImageInfo::getPublishRequested, true);
        Integer selectedStatus = switch (status) {
            case "all" -> null;
            case "approved" -> ImageStatus.COMPLETED;
            case "rejected" -> ImageStatus.REJECTED;
            case "review" -> ImageStatus.REVIEW_REQUIRED;
            case "processing" -> ImageStatus.PROCESSING;
            default -> throw BusinessException.badRequest("审核状态参数错误");
        };
        if (selectedStatus != null) conditions.eq(ImageInfo::getStatus, selectedStatus);
        if (!"all".equals(rating)) {
            if (!Set.of(ContentRating.GENERAL, ContentRating.RESTRICTED).contains(rating)) {
                throw BusinessException.badRequest("内容分级参数错误");
            }
            conditions.eq(ImageInfo::getContentRating, rating);
        }
        String search = query.strip();
        if (!search.isBlank()) conditions.and(nested -> nested.like(ImageInfo::getTitle, search)
                .or().like(ImageInfo::getUserDescription, search).or().like(ImageInfo::getFailureReason, search));
        conditions.orderByDesc(ImageInfo::getUpdateTime).orderByDesc(ImageInfo::getId);
        Page<ImageInfo> result = images.selectPage(new Page<>(page, size), conditions);
        return new ImageDtos.PageView<>(views(result.getRecords()), result.getTotal(), page, size);
    }

    public ImageInfo reviewableImage(long id, long userId) {
        requireAdmin(userId);
        return requireSubmitted(images.selectById(id));
    }

    @Transactional
    public AdminDtos.AdminImage review(long id, long reviewerId, AdminDtos.ReviewInput input) {
        requireAdmin(reviewerId);
        if (input == null || input.version() == null || input.version() < 0
                || !Set.of("APPROVE", "REJECT").contains(input.decision() == null ? "" : input.decision())
                || !Set.of(ContentRating.GENERAL, ContentRating.RESTRICTED).contains(input.contentRating() == null ? "" : input.contentRating())
                || input.reason() == null || input.reason().isBlank() || input.reason().length() > 1000) {
            throw BusinessException.badRequest("请填写有效的审核决定、分级及审核理由");
        }
        ImageInfo image = requireSubmitted(images.lockById(id));
        if (!input.version().equals(image.getVersion())) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已更新，请刷新审核列表后重新核查");
        }
        if ("APPROVE".equals(input.decision()) && Boolean.TRUE.equals(image.getRestrictedSubmission())
                && !ContentRating.RESTRICTED.equals(input.contentRating())) {
            throw BusinessException.badRequest("作者选择了限制级发布，通过时必须保留限制级分级");
        }
        String reason = input.reason().strip();
        int previousStatus = image.getStatus();
        int previousVersion = image.getVersion();
        String previousToken = value(image.getAnalysisToken());
        boolean approve = "APPROVE".equals(input.decision());
        LocalDateTime reviewedAt = LocalDateTime.now();
        image.setStatus(approve ? ImageStatus.COMPLETED : ImageStatus.REJECTED);
        image.setContentRating(input.contentRating());
        image.setFailureReason(approve ? "" : ReviewFeedback.bounded(reason, 200));
        try {
            image.setReviewFeedback(approve ? "" : json.writeValueAsString(
                    new ReviewFeedback("manual", false, reason, List.of())));
        } catch (IOException impossible) {
            throw new IllegalStateException("Could not save manual review feedback");
        }
        image.setManualReviewDecision(input.decision());
        image.setManualReviewReason(reason);
        image.setManualReviewTime(reviewedAt);
        image.setAiPreviewAdopted(false);
        image.setAnalysisToken(UUID.randomUUID().toString());
        if (images.updateById(image) != 1) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已更新，请刷新审核列表后重新核查");
        }
        // The audit insert shares this transaction; no API exposes mutation or deletion of earlier decisions.
        jdbc.update("""
                INSERT INTO image_review_audit(image_id,reviewer_id,decision,content_rating,reason,previous_status,
                ai_status,ai_provider,ai_reason,ai_feedback,analysis_token,image_version,create_time)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, image.getId(), reviewerId, input.decision(), input.contentRating(), reason, previousStatus,
                image.getAiReviewStatus(), value(image.getAiProvider()), value(image.getAiReviewReason()),
                value(image.getAiReviewFeedback()), previousToken, previousVersion, reviewedAt);
        events.publishEvent(new ImageChanged("image.analysis", id, image.getUserId()));
        events.publishEvent(new ImageChanged("image.visibility", id, null));
        if (approve) events.publishEvent(new ImageChanged("image.updated", id, null));
        return views(List.of(image)).getFirst();
    }

    private void requireAdmin(long userId) {
        User user = users.selectById(userId);
        if (user == null || !"ADMIN".equals(user.getRole())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "仅管理员可以访问审核工作台");
        }
    }

    private ImageInfo requireSubmitted(ImageInfo image) {
        if (image == null || !Boolean.TRUE.equals(image.getPublishRequested())) throw BusinessException.notFound();
        return image;
    }

    private List<AdminDtos.AdminImage> views(List<ImageInfo> records) {
        if (records.isEmpty()) return List.of();
        Map<Long, User> authors = new HashMap<>();
        users.selectByIds(records.stream().map(ImageInfo::getUserId).distinct().toList())
                .forEach(user -> authors.put(user.getId(), user));
        return records.stream().map(image -> {
            User author = authors.get(image.getUserId());
            return new AdminDtos.AdminImage(image.getId(), image.getUserId(), author == null ? "用户" : author.getNickname(),
                    author == null ? "" : value(author.getAvatar()), image.getTitle(), value(image.getUserDescription()),
                    value(image.getAiProvider()), "/api/admin/images/" + image.getId() + "/file", image.getWidth(), image.getHeight(),
                    tags(image.getAiTags()), value(image.getAiDescription()), image.getStatus(), value(image.getFailureReason()),
                    image.getLikeCount(), image.getCommentCount(), image.getCreateTime(), true,
                    Boolean.TRUE.equals(image.getGenerateAiDescription()), value(image.getAiGuidance()), image.getContentRating(),
                    image.getVersion(), image.getAiReviewStatus(), value(image.getAiReviewReason()), feedback(image.getAiReviewFeedback()),
                    value(image.getManualReviewDecision()), value(image.getManualReviewReason()), image.getManualReviewTime(),
                    feedback(image.getReviewFeedback()), value(image.getManualReviewDecision()).isBlank() ? "AI" : "MANUAL",
                    Boolean.TRUE.equals(image.getRestrictedSubmission()));
        }).toList();
    }

    private List<String> tags(String value) {
        try {
            List<String> tags = json.readValue(value == null ? "[]" : value, new TypeReference<>() { });
            return tags == null ? List.of() : tags;
        } catch (IOException malformed) { return List.of(); }
    }

    private ReviewFeedback feedback(String value) {
        if (value == null || value.isBlank()) return null;
        try { return json.readValue(value, ReviewFeedback.class); }
        catch (IOException | IllegalArgumentException malformed) { return null; }
    }

    private String value(String value) { return value == null ? "" : value; }
}
