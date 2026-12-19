package com.picmind.image;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.picmind.ai.AnalysisRequested;
import com.picmind.ai.ReviewFeedback;
import com.picmind.ai.VisionResult;
import com.picmind.common.BusinessException;
import com.picmind.common.TextModeration;
import com.picmind.entity.ImageInfo;
import com.picmind.entity.ImageLike;
import com.picmind.entity.User;
import com.picmind.event.ImageChanged;
import com.picmind.mapper.ImageMapper;
import com.picmind.mapper.LikeMapper;
import com.picmind.mapper.UserMapper;
import com.picmind.storage.FileStorage;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ImageService {
    // Match the whitespace trimmed by the frontend, including legacy multiline and Unicode-only results.
    private static final String NON_BLANK_EXPLANATION = "[^\t\n\u000B\f\r \u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF]";
    private static final Pattern EXPLANATION_TEXT = Pattern.compile(NON_BLANK_EXPLANATION);
    private final ImageMapper images;
    private final UserMapper users;
    private final LikeMapper likes;
    private final FileStorage storage;
    private final ObjectMapper json;
    private final ApplicationEventPublisher events;
    private final TextModeration moderation;
    private final AiPreviewService previews;

    public ImageService(ImageMapper images, UserMapper users, LikeMapper likes, FileStorage storage,
                        ObjectMapper json, ApplicationEventPublisher events, TextModeration moderation,
                        AiPreviewService previews) {
        this.images = images;
        this.users = users;
        this.likes = likes;
        this.storage = storage;
        this.json = json;
        this.events = events;
        this.moderation = moderation;
        this.previews = previews;
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.ImageView upload(long userId, String title, MultipartFile file) throws IOException {
        return upload(userId, title, "", file);
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.ImageView upload(long userId, String title, String description, MultipartFile file) throws IOException {
        return upload(userId, title, description, file, "PUBLISH", true, "");
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.ImageView upload(long userId, String title, String description, MultipartFile file,
                                      String disposition, boolean generateAiDescription, String aiGuidance) throws IOException {
        return upload(userId, title, description, file, disposition, generateAiDescription, aiGuidance, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.ImageView upload(long userId, String title, String description, MultipartFile file,
                                      String disposition, boolean generateAiDescription, String aiGuidance,
                                      String aiPreviewToken) throws IOException {
        return upload(userId, title, description, file, disposition, generateAiDescription, aiGuidance, aiPreviewToken, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.ImageView upload(long userId, String title, String description, MultipartFile file,
                                      String disposition, boolean generateAiDescription, String aiGuidance,
                                      String aiPreviewToken, boolean restrictedSubmission) throws IOException {
        return views(List.of(createImage(userId, title, description, file, disposition, generateAiDescription,
                aiGuidance, aiPreviewToken, restrictedSubmission, null, 0)), userId).getFirst();
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.BatchUploadView uploadBatch(long userId, List<MultipartFile> files,
                                                 ImageDtos.BatchUploadInput input) throws IOException {
        if (input == null || files == null || files.isEmpty() || files.size() > 5 || input.images() == null
                || input.images().size() != files.size()) {
            throw BusinessException.badRequest("一次发布需选择 1 至 5 张图片，并为每张图片提供对应的 AI 设置");
        }
        validateDisposition(input.disposition());
        for (int index = 0; index < files.size(); index++) {
            ImageDtos.BatchImageInput item = input.images().get(index);
            if (item == null || files.get(index) == null || files.get(index).isEmpty()) {
                throw BusinessException.badRequest("图片及其 AI 设置不能为空");
            }
            validateContent(input.title(), input.description(), item.generateAiDescription(), item.aiGuidance(),
                    input.restrictedSubmission());
            if (item.aiPreviewToken() != null && item.aiPreviewToken().length() > 36) {
                throw BusinessException.badRequest("AI 预览凭证无效，请重新预览");
            }
        }
        String publicationId = UUID.randomUUID().toString();
        List<ImageInfo> created = new ArrayList<>();
        for (int index = 0; index < files.size(); index++) {
            ImageDtos.BatchImageInput item = input.images().get(index);
            created.add(createImage(userId, input.title(), input.description(), files.get(index), input.disposition(),
                    item.generateAiDescription(), item.aiGuidance(), item.aiPreviewToken(), input.restrictedSubmission(),
                    publicationId, index));
        }
        return new ImageDtos.BatchUploadView(publicationId, views(created, userId));
    }

    private void validateDisposition(String disposition) {
        if (!"DRAFT".equals(disposition) && !"PUBLISH".equals(disposition)) {
            throw BusinessException.badRequest("请选择发布或保存到个人仓库");
        }
    }

    private ImageInfo createImage(long userId, String title, String description, MultipartFile file,
                                  String disposition, boolean generateAiDescription, String aiGuidance,
                                  String aiPreviewToken, boolean restrictedSubmission,
                                  String publicationId, int publicationPosition) throws IOException {
        validateDisposition(disposition);
        ImageDtos.DraftInput content = validateContent(title, description, generateAiDescription, aiGuidance, restrictedSubmission);
        FileStorage.StoredFile stored = storage.store(file);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(stored.key());
                }
            }
        });
        ImageInfo image = new ImageInfo();
        image.setUserId(userId);
        image.setPublicationId(publicationId);
        image.setPublicationPosition(publicationPosition);
        applyContent(image, content);
        image.setPublishRequested("PUBLISH".equals(disposition));
        image.setAiProvider("");
        image.setStorageKey(stored.key());
        image.setUrl("pending");
        image.setContentType(stored.contentType());
        image.setWidth(stored.width());
        image.setHeight(stored.height());
        image.setAiTags("[]");
        image.setAiDescription("");
        image.setStatus(ImageStatus.PROCESSING);
        image.setAnalysisToken(UUID.randomUUID().toString());
        image.setFailureReason("");
        image.setReviewFeedback("");
        image.setLikeCount(0);
        image.setCommentCount(0);
        image.setVersion(0);
        image.setDeleted(0);
        if (hasPreviewToken(aiPreviewToken)) {
            adopt(image, previews.adopt(aiPreviewToken, userId, storage.path(stored.key()),
                    content.aiGuidance(), generateAiDescription, restrictedSubmission));
            if (Boolean.TRUE.equals(image.getPublishRequested())) image.setStatus(ImageStatus.COMPLETED);
        }
        images.insert(image);
        image.setUrl("/api/images/" + image.getId() + "/file");
        images.updateById(image);
        if (Boolean.TRUE.equals(image.getPublishRequested()) && !Boolean.TRUE.equals(image.getAiPreviewAdopted())) {
            events.publishEvent(new AnalysisRequested(image.getId(), image.getAnalysisToken()));
        }
        events.publishEvent(new ImageChanged(Boolean.TRUE.equals(image.getPublishRequested()) ? "image.analysis" : "image.updated",
                image.getId(), userId));
        if (isPublic(image)) events.publishEvent(new ImageChanged("image.published", image.getId(), null));
        return image;
    }

    public ImageDtos.PageView<ImageDtos.ImageView> list(long userId, boolean mine, String query, long page, long size) {
        return list(userId, mine, query, page, size, null);
    }

    public ImageDtos.PageView<ImageDtos.ImageView> list(long userId, boolean mine, String query, long page, long size, Long authorId) {
        return list(userId, mine, query, page, size, authorId, "all");
    }

    public ImageDtos.PageView<ImageDtos.ImageView> list(long userId, boolean mine, String query, long page, long size,
                                                      Long authorId, String collection) {
        return list(userId, mine, query, page, size, authorId, collection, ImageFilters.defaults());
    }

    public ImageDtos.PageView<ImageDtos.ImageView> list(long userId, boolean mine, String query, long page, long size,
                                                      Long authorId, String collection, ImageFilters filters) {
        return list(userId, mine, query, page, size, authorId, collection, filters, false);
    }

    public ImageDtos.PageView<ImageDtos.ImageView> list(long userId, boolean mine, String query, long page, long size,
                                                      Long authorId, String collection, ImageFilters filters, boolean grouped) {
        if (!Set.of("all", "published", "drafts").contains(collection)) {
            throw BusinessException.badRequest("无效的图片分类");
        }
        boolean ownCollection = mine || (authorId != null && authorId == userId);
        if (!ownCollection && "drafts".equals(collection)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "个人仓库仅本人可见");
        }
        var conditions = Wrappers.<ImageInfo>lambdaQuery();
        if (showRestricted(userId)) conditions.in(ImageInfo::getContentRating, ContentRating.GENERAL, ContentRating.RESTRICTED);
        else conditions.eq(ImageInfo::getContentRating, ContentRating.GENERAL);
        // The requested rating only narrows the account's existing permission, including pagination totals.
        if ("general".equals(filters.rating())) conditions.eq(ImageInfo::getContentRating, ContentRating.GENERAL);
        else if ("restricted".equals(filters.rating())) conditions.eq(ImageInfo::getContentRating, ContentRating.RESTRICTED);
        if (mine) {
            conditions.eq(ImageInfo::getUserId, userId);
        } else if (authorId != null) {
            conditions.eq(ImageInfo::getUserId, authorId);
            if (authorId != userId) {
                conditions.eq(ImageInfo::getPublishRequested, true).eq(ImageInfo::getStatus, ImageStatus.COMPLETED);
            }
        } else {
            conditions.eq(ImageInfo::getPublishRequested, true).eq(ImageInfo::getStatus, ImageStatus.COMPLETED);
        }
        if (ownCollection && !"all".equals(collection)) {
            conditions.eq(ImageInfo::getPublishRequested, "published".equals(collection));
        }
        if (query != null && !query.isBlank()) {
            String escaped = query.strip().replace("!", "!!").replace("%", "!%").replace("_", "!_");
            // Bound parameters, with explicit LIKE escaping so user wildcards remain literal.
            conditions.and(w -> w.apply("title LIKE {0} ESCAPE '!'", "%" + escaped + "%")
                    .or().apply("ai_tags LIKE {0} ESCAPE '!'", "%" + escaped + "%")
                    .or().apply("user_description LIKE {0} ESCAPE '!'", "%" + escaped + "%")
                    .or().apply("ai_description LIKE {0} ESCAPE '!'", "%" + escaped + "%"));
        }
        if (!"all".equals(filters.period())) {
            int days = switch (filters.period()) {
                case "day" -> 1;
                case "week" -> 7;
                case "month" -> 30;
                default -> throw new IllegalStateException("Unvalidated period");
            };
            conditions.ge(ImageInfo::getCreateTime, LocalDateTime.now().minusDays(days));
        }
        switch (filters.orientation()) {
            case "landscape" -> conditions.apply("width > height");
            case "portrait" -> conditions.apply("width < height");
            case "square" -> conditions.apply("width = height");
            default -> { }
        }
        if ("with".equals(filters.explanation())) {
            conditions.eq(ImageInfo::getGenerateAiDescription, true)
                    .apply("ai_description REGEXP {0}", NON_BLANK_EXPLANATION);
        } else if ("without".equals(filters.explanation())) {
            conditions.and(w -> w.eq(ImageInfo::getGenerateAiDescription, false)
                    .or().isNull(ImageInfo::getGenerateAiDescription)
                    .or().isNull(ImageInfo::getAiDescription)
                    .or().apply("NOT (ai_description REGEXP {0})", NON_BLANK_EXPLANATION));
        }
        Page<ImageInfo> result;
        if (grouped) {
            // Custom SQL needs an explicit logical-delete condition. No hidden row can become a group's cover.
            conditions.eq(ImageInfo::getDeleted, 0);
            String rankOrder = "publication_position ASC, id ASC";
            String resultOrder = "create_time DESC, id DESC";
            if ("popular".equals(filters.sort())) {
                rankOrder = "like_count DESC, publication_position ASC, id ASC";
                resultOrder = "like_count DESC, create_time DESC, id DESC";
            } else if ("discussed".equals(filters.sort())) {
                rankOrder = "comment_count DESC, publication_position ASC, id ASC";
                resultOrder = "comment_count DESC, create_time DESC, id DESC";
            }
            Page<ImageInfo> pagination = Page.of(page, size);
            pagination.setOptimizeCountSql(false);
            result = images.selectGroupedPage(pagination, conditions, rankOrder, resultOrder);
        } else {
            if ("popular".equals(filters.sort())) conditions.orderByDesc(ImageInfo::getLikeCount);
            else if ("discussed".equals(filters.sort())) conditions.orderByDesc(ImageInfo::getCommentCount);
            conditions.orderByDesc(ImageInfo::getCreateTime, ImageInfo::getId);
            result = images.selectPage(Page.of(page, size), conditions);
        }
        return new ImageDtos.PageView<>(views(result.getRecords(), userId), result.getTotal(), page, size);
    }

    public ImageDtos.ImageView detail(long id, long userId) {
        return views(List.of(requireVisible(id, userId)), userId).getFirst();
    }

    public List<ImageDtos.ImageView> publication(long id, long userId) {
        ImageInfo anchor = requireVisible(id, userId);
        if (anchor.getPublicationId() == null) return views(List.of(anchor), userId);
        boolean restricted = showRestricted(userId);
        List<ImageInfo> visible = images.selectList(Wrappers.<ImageInfo>lambdaQuery()
                        .eq(ImageInfo::getPublicationId, anchor.getPublicationId())
                        .eq(ImageInfo::getUserId, anchor.getUserId())
                        .orderByAsc(ImageInfo::getPublicationPosition, ImageInfo::getId))
                .stream().filter(image -> canView(image, userId, restricted)).toList();
        return views(visible, userId);
    }

    @Transactional
    public ImageDtos.ImageView updateText(long id, long userId, ImageDtos.TextInput input) {
        ImageInfo image = images.lockById(id);
        requireOwner(image, userId);
        requireRatingAccess(image, userId);
        ImageDtos.DraftInput content = validateContent(input.title(), input.description(),
                Boolean.TRUE.equals(image.getGenerateAiDescription()), image.getAiGuidance(),
                Boolean.TRUE.equals(image.getRestrictedSubmission()));
        applyContent(image, content);
        if (images.updateById(image) != 1) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已更新，请重试");
        }
        events.publishEvent(new ImageChanged("image.updated", id,
                isPublic(image) ? null : userId));
        return views(List.of(image), userId).getFirst();
    }

    @Transactional
    public ImageDtos.ImageView updateDraft(long id, long userId, ImageDtos.DraftInput input) {
        ImageInfo image = images.lockById(id);
        requireDraft(image, userId);
        updateDraftContent(image, userId, input);
        update(image);
        events.publishEvent(new ImageChanged("image.updated", id, userId));
        return views(List.of(image), userId).getFirst();
    }

    @Transactional
    public ImageDtos.ImageView publish(long id, long userId, ImageDtos.DraftInput input) {
        ImageInfo image = images.lockById(id);
        requireDraft(image, userId);
        publishImage(image, userId, input);
        return views(List.of(image), userId).getFirst();
    }

    @Transactional
    public ImageDtos.BatchUploadView publishPublication(long id, long userId, ImageDtos.PublicationPublishInput input) {
        ImageInfo anchor = images.selectById(id);
        requireDraft(anchor, userId);
        if (input == null || input.images() == null || input.images().isEmpty() || input.images().size() > 5
                || input.images().stream().anyMatch(item -> item == null || item.id() == null || item.content() == null)) {
            throw BusinessException.badRequest("请为本组的 1 至 5 张草稿提供完整的发布设置");
        }
        List<ImageInfo> drafts = anchor.getPublicationId() == null ? List.of(anchor)
                : images.selectList(Wrappers.<ImageInfo>lambdaQuery().eq(ImageInfo::getPublicationId, anchor.getPublicationId())
                .eq(ImageInfo::getUserId, userId).eq(ImageInfo::getPublishRequested, false).orderByAsc(ImageInfo::getId));
        Set<Long> submitted = new HashSet<>();
        input.images().forEach(item -> submitted.add(item.id()));
        if (submitted.size() != input.images().size() || drafts.size() != submitted.size()
                || !submitted.equals(new HashSet<>(drafts.stream().map(ImageInfo::getId).toList()))) {
            throw new BusinessException(HttpStatus.CONFLICT, "本组草稿已变化，请刷新后完整提交");
        }
        // Lock every member in a fixed order before changing any. A racing publish cannot leave a partial group.
        List<ImageInfo> locked = drafts.stream().map(ImageInfo::getId).sorted().map(images::lockById).toList();
        Map<Long, ImageDtos.DraftInput> contents = new HashMap<>();
        input.images().forEach(item -> contents.put(item.id(), item.content()));
        boolean restricted = showRestricted(userId);
        for (ImageInfo image : locked) {
            if (image != null && image.getUserId() == userId
                    && !ContentRating.canView(image.getContentRating(), restricted)) {
                throw new BusinessException(HttpStatus.CONFLICT, "本组包含当前隐藏的限制级草稿，请先开启限制级内容显示后完整发布");
            }
            requireDraft(image, userId);
            ImageDtos.DraftInput content = contents.get(image.getId());
            validateContent(content.title(), content.description(), content.generateAiDescription(), content.aiGuidance(),
                    content.restrictedSubmission());
            if (content.aiPreviewToken() != null && content.aiPreviewToken().length() > 36) {
                throw BusinessException.badRequest("AI 预览凭证无效，请重新预览");
            }
        }
        for (ImageInfo image : locked) publishImage(image, userId, contents.get(image.getId()));
        List<ImageInfo> ordered = locked.stream().sorted(Comparator.comparing(ImageInfo::getPublicationPosition)
                .thenComparing(ImageInfo::getId)).toList();
        return new ImageDtos.BatchUploadView(anchor.getPublicationId(), views(ordered, userId));
    }

    private void publishImage(ImageInfo image, long userId, ImageDtos.DraftInput input) {
        long id = image.getId();
        updateDraftContent(image, userId, input);
        image.setPublishRequested(true);
        image.setAnalysisToken(UUID.randomUUID().toString());
        boolean adopted = Boolean.TRUE.equals(image.getAiPreviewAdopted());
        clearManualReview(image);
        image.setStatus(adopted ? ImageStatus.COMPLETED : ImageStatus.PROCESSING);
        if (!adopted) clearPreview(image);
        image.setFailureReason("");
        image.setReviewFeedback("");
        update(image);
        if (!adopted) events.publishEvent(new AnalysisRequested(id, image.getAnalysisToken()));
        events.publishEvent(new ImageChanged("image.analysis", id, userId));
        if (adopted) events.publishEvent(new ImageChanged("image.published", id, null));
    }

    @Transactional
    public ImageDtos.ImageView revise(long id, long userId) {
        ImageInfo image = images.lockById(id);
        requireOwner(image, userId);
        requireRatingAccess(image, userId);
        if (!Boolean.TRUE.equals(image.getPublishRequested())) {
            return views(List.of(image), userId).getFirst();
        }
        if (image.getStatus() != ImageStatus.REJECTED && image.getStatus() != ImageStatus.FAILED
                && image.getStatus() != ImageStatus.REVIEW_REQUIRED) {
            throw new BusinessException(HttpStatus.CONFLICT, "仅审核未通过、待复核或处理失败的图片可以修改后重新提交");
        }
        if (image.getStatus() == ImageStatus.REJECTED
                && (image.getReviewFeedback() == null || image.getReviewFeedback().isBlank())) {
            try {
                image.setReviewFeedback(json.writeValueAsString(ReviewFeedback.legacy(image.getFailureReason())));
            } catch (IOException failure) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "审核说明暂时无法保存，请稍后重试");
            }
        }
        image.setPublishRequested(false);
        image.setStatus(ImageStatus.PROCESSING);
        image.setAnalysisToken(UUID.randomUUID().toString());
        clearPreview(image);
        // Keep the last review available while the owner edits; publishing starts a fresh review.
        update(image);
        events.publishEvent(new ImageChanged("image.updated", id, userId));
        return views(List.of(image), userId).getFirst();
    }

    @Transactional(rollbackFor = Exception.class)
    public ImageDtos.ImageView replaceFile(long id, long userId, MultipartFile file) throws IOException {
        ImageInfo image = images.lockById(id);
        requireDraft(image, userId);
        FileStorage.StoredFile stored = storage.store(file);
        String previousKey = image.getStorageKey();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) storage.delete(stored.key());
            }

            @Override
            public void afterCommit() {
                storage.delete(previousKey);
            }
        });
        image.setStorageKey(stored.key());
        image.setContentType(stored.contentType());
        image.setWidth(stored.width());
        image.setHeight(stored.height());
        image.setUrl("/api/images/" + id + "/file?v=" + UUID.randomUUID());
        image.setAnalysisToken(UUID.randomUUID().toString());
        image.setStatus(ImageStatus.PROCESSING);
        clearPreview(image);
        image.setContentRating(ContentRating.GENERAL);
        update(image);
        events.publishEvent(new ImageChanged("image.updated", id, userId));
        return views(List.of(image), userId).getFirst();
    }

    private void updateDraftContent(ImageInfo image, long userId, ImageDtos.DraftInput input) {
        ImageDtos.DraftInput content = validateContent(input.title(), input.description(), input.generateAiDescription(),
                input.aiGuidance(), input.restrictedSubmission());
        boolean keepPreview = Boolean.TRUE.equals(image.getAiPreviewAdopted())
                && !Boolean.TRUE.equals(input.discardAiPreview())
                && Boolean.TRUE.equals(content.generateAiDescription())
                && content.restrictedSubmission() == Boolean.TRUE.equals(image.getRestrictedSubmission())
                && content.aiGuidance().equals(image.getAiGuidance());
        applyContent(image, content);
        if (hasPreviewToken(input.aiPreviewToken())) {
            adopt(image, previews.adopt(input.aiPreviewToken(), userId, storage.path(image.getStorageKey()),
                    content.aiGuidance(), Boolean.TRUE.equals(content.generateAiDescription()), content.restrictedSubmission()));
        } else if (!keepPreview) {
            clearPreview(image);
        }
    }

    private boolean hasPreviewToken(String token) {
        return token != null && !token.isBlank();
    }

    private void adopt(ImageInfo image, VisionResult result) {
        boolean restrictedSubmission = Boolean.TRUE.equals(image.getRestrictedSubmission());
        if (!result.safe() || result.reviewRequired() || !ContentRating.isKnown(result.contentRating())) {
            throw new BusinessException(HttpStatus.CONFLICT, "预览与当前发布模式不一致，请重新预览后采用");
        }
        try {
            image.setAiTags(json.writeValueAsString(result.tags()));
        } catch (IOException failure) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI 预览暂不可用，请重试");
        }
        image.setAiDescription(result.description());
        image.setAiProvider(result.provider());
        image.setContentRating(restrictedSubmission ? ContentRating.RESTRICTED : result.contentRating());
        image.setAiReviewStatus(ImageStatus.COMPLETED);
        image.setAiReviewReason("");
        image.setAiReviewFeedback("");
        clearManualReview(image);
        image.setAiPreviewAdopted(true);
    }

    private void clearPreview(ImageInfo image) {
        clearManualReview(image);
        image.setAiReviewStatus(null);
        image.setAiReviewReason("");
        image.setAiReviewFeedback("");
        image.setAiPreviewAdopted(false);
        image.setAiTags("[]");
        image.setAiDescription("");
        image.setAiProvider("");
    }

    private void clearManualReview(ImageInfo image) {
        image.setManualReviewDecision("");
        image.setManualReviewReason("");
        image.setManualReviewTime(null);
    }

    public ImageInfo requireVisible(long id, long userId) {
        ImageInfo image = images.selectById(id);
        if (!canView(image, userId, showRestricted(userId))) {
            throw BusinessException.notFound();
        }
        return image;
    }

    private boolean canView(ImageInfo image, long userId, boolean restricted) {
        return image != null && (isPublic(image) || image.getUserId() == userId)
                && ContentRating.canView(image.getContentRating(), restricted);
    }

    @Transactional
    public void delete(long id, long userId) {
        ImageInfo image = images.lockById(id);
        requireOwner(image, userId);
        images.deleteById(id);
        events.publishEvent(new ImageChanged("image.deleted", id,
                isPublic(image) ? null : userId));
    }

    @Transactional
    public void retry(long id, long userId) {
        ImageInfo image = images.lockById(id);
        requireOwner(image, userId);
        requireRatingAccess(image, userId);
        if (!Boolean.TRUE.equals(image.getPublishRequested()) || image.getStatus() != ImageStatus.FAILED) {
            throw BusinessException.badRequest("仅识别失败的图片可以重试");
        }
        image.setStatus(ImageStatus.PROCESSING);
        image.setFailureReason("");
        image.setReviewFeedback("");
        clearPreview(image);
        image.setAnalysisToken(UUID.randomUUID().toString());
        image.setAiProvider("");
        if (images.updateById(image) != 1) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已更新，请刷新后重试");
        }
        events.publishEvent(new AnalysisRequested(id, image.getAnalysisToken()));
        events.publishEvent(new ImageChanged("image.analysis", id, userId));
    }

    private void requireOwner(ImageInfo image, long userId) {
        if (image == null || image.getUserId() != userId) {
            throw BusinessException.notFound();
        }
    }

    private void requireDraft(ImageInfo image, long userId) {
        requireOwner(image, userId);
        requireRatingAccess(image, userId);
        if (Boolean.TRUE.equals(image.getPublishRequested())) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已提交发布，请刷新页面");
        }
    }

    private boolean isPublic(ImageInfo image) {
        return Boolean.TRUE.equals(image.getPublishRequested()) && image.getStatus() == ImageStatus.COMPLETED;
    }

    private boolean showRestricted(long userId) {
        User user = users.selectById(userId);
        return user != null && Boolean.TRUE.equals(user.getShowRestricted());
    }

    private void requireRatingAccess(ImageInfo image, long userId) {
        if (!ContentRating.canView(image.getContentRating(), showRestricted(userId))) throw BusinessException.notFound();
    }

    private ImageDtos.DraftInput validateContent(String title, String description, Boolean generateAiDescription, String guidance,
                                                boolean restrictedSubmission) {
        if (title == null || title.isBlank() || title.strip().length() > 80 || generateAiDescription == null) {
            throw BusinessException.badRequest("图片标题不能为空且最多 80 字，并请选择是否生成 AI 解释");
        }
        String introduction = description == null ? "" : description.strip();
        String direction = guidance == null ? "" : guidance.strip();
        if (introduction.length() > 2000 || direction.length() > 300) {
            throw BusinessException.badRequest("图片介绍最多 2000 字，AI 关键词最多 300 字");
        }
        moderation.validate(title, "标题");
        moderation.validate(introduction, "图片介绍");
        moderation.validate(direction, "引导关键词");
        return new ImageDtos.DraftInput(title.strip(), introduction, generateAiDescription, direction, null, false, restrictedSubmission);
    }

    private void applyContent(ImageInfo image, ImageDtos.DraftInput input) {
        image.setTitle(input.title());
        image.setUserDescription(input.description());
        image.setGenerateAiDescription(input.generateAiDescription());
        image.setRestrictedSubmission(input.restrictedSubmission());
        image.setAiGuidance(input.aiGuidance());
    }

    private void update(ImageInfo image) {
        if (images.updateById(image) != 1) {
            throw new BusinessException(HttpStatus.CONFLICT, "图片已更新，请刷新后重试");
        }
    }

    private List<ImageDtos.ImageView> views(List<ImageInfo> records, long userId) {
        if (records.isEmpty()) {
            return List.of();
        }
        Map<Long, User> authors = new HashMap<>();
        users.selectByIds(records.stream().map(ImageInfo::getUserId).distinct().toList())
                .forEach(user -> authors.put(user.getId(), user));
        Set<Long> liked = new HashSet<>();
        likes.selectList(Wrappers.<ImageLike>lambdaQuery().eq(ImageLike::getUserId, userId)
                .in(ImageLike::getImageId, records.stream().map(ImageInfo::getId).toList()))
                .forEach(like -> liked.add(like.getImageId()));
        Map<String, Integer> publicationSizes = new HashMap<>();
        Map<Long, Integer> publicationIndexes = new HashMap<>();
        List<String> publications = records.stream().map(ImageInfo::getPublicationId).filter(java.util.Objects::nonNull)
                .distinct().toList();
        if (!publications.isEmpty()) {
            boolean restricted = showRestricted(userId);
            images.selectList(Wrappers.<ImageInfo>lambdaQuery().in(ImageInfo::getPublicationId, publications)
                            .orderByAsc(ImageInfo::getPublicationPosition, ImageInfo::getId))
                    .stream().filter(image -> canView(image, userId, restricted))
                    .forEach(image -> {
                        int index = publicationSizes.getOrDefault(image.getPublicationId(), 0);
                        publicationIndexes.put(image.getId(), index);
                        publicationSizes.put(image.getPublicationId(), index + 1);
                    });
        }
        return records.stream().map(image -> new ImageDtos.ImageView(image.getId(), image.getUserId(),
                authors.containsKey(image.getUserId()) ? authors.get(image.getUserId()).getNickname() : "用户",
                authors.containsKey(image.getUserId()) ? authors.get(image.getUserId()).getAvatar() : "",
                image.getTitle(), image.getUserDescription() == null ? "" : image.getUserDescription(),
                image.getAiProvider() == null ? "" : image.getAiProvider(), image.getUrl(), image.getWidth(),
                image.getHeight(), tags(image.getAiTags()), visibleAiDescription(image), image.getStatus(),
                image.getUserId() == userId ? image.getFailureReason() : "", image.getLikeCount(),
                image.getCommentCount(), liked.contains(image.getId()), image.getCreateTime(),
                Boolean.TRUE.equals(image.getPublishRequested()), Boolean.TRUE.equals(image.getGenerateAiDescription()),
                image.getUserId() == userId && image.getAiGuidance() != null ? image.getAiGuidance() : "",
                Boolean.TRUE.equals(image.getAiPreviewAdopted()), image.getUserId() == userId ? feedback(image) : null,
                image.getContentRating(), image.getManualReviewDecision() != null && !image.getManualReviewDecision().isBlank()
                        ? "MANUAL" : "AI", image.getUserId() == userId && image.getManualReviewReason() != null
                        ? image.getManualReviewReason() : "", Boolean.TRUE.equals(image.getRestrictedSubmission()),
                image.getPublicationId(), publicationIndexes.getOrDefault(image.getId(), 0),
                image.getPublicationId() == null ? 1 : publicationSizes.getOrDefault(image.getPublicationId(), 1))).toList();
    }

    private String visibleAiDescription(ImageInfo image) {
        String description = image.getAiDescription();
        return Boolean.TRUE.equals(image.getGenerateAiDescription()) && description != null && EXPLANATION_TEXT.matcher(description).find()
                ? description : "";
    }

    private ReviewFeedback feedback(ImageInfo image) {
        if (image.getReviewFeedback() != null && !image.getReviewFeedback().isBlank()) {
            try {
                ReviewFeedback saved = json.readValue(image.getReviewFeedback(), ReviewFeedback.class);
                return saved == null ? ReviewFeedback.legacy(image.getFailureReason()) : saved;
            } catch (IOException | IllegalArgumentException malformed) {
                return ReviewFeedback.legacy(image.getFailureReason());
            }
        }
        if (image.getStatus() == ImageStatus.REJECTED) {
            return ReviewFeedback.legacy(image.getFailureReason());
        }
        return null;
    }

    private List<String> tags(String value) {
        try {
            return json.readValue(value, new TypeReference<>() { });
        } catch (IOException e) {
            return List.of();
        }
    }
}
