package com.picmind.image;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.picmind.ai.VisionClient;
import com.picmind.ai.VisionResult;
import com.picmind.ai.ReviewFeedback;
import com.picmind.auth.RateLimiter;
import com.picmind.common.BusinessException;
import com.picmind.common.TextModeration;
import com.picmind.entity.ImageInfo;
import com.picmind.mapper.ImageMapper;
import com.picmind.mapper.UserMapper;
import com.picmind.storage.FileStorage;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

/** Only server-produced, owner/file/guidance-bound previews can become publication metadata. */
@Service
public class AiPreviewService {
    static final String KEY_PREFIX = "image-ai-preview:";
    private static final String POLICY_VERSION = "balanced-review-v3";
    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private final FileStorage storage;
    private final VisionClient vision;
    private final StringRedisTemplate redis;
    private final RateLimiter limiter;
    private final ObjectMapper json;
    private final ImageMapper images;
    private final TextModeration moderation;
    private final UserMapper users;
    private final Semaphore capacity = new Semaphore(4);
    private final Set<Long> activeUsers = ConcurrentHashMap.newKeySet();

    public AiPreviewService(FileStorage storage, VisionClient vision, StringRedisTemplate redis,
                            RateLimiter limiter, ObjectMapper json, ImageMapper images, TextModeration moderation,
                            UserMapper users) {
        this.storage = storage;
        this.vision = vision;
        this.redis = redis;
        this.limiter = limiter;
        this.json = json;
        this.images = images;
        this.moderation = moderation;
        this.users = users;
    }

    public ImageDtos.PreviewView previewUpload(long userId, MultipartFile file, String guidance) {
        return previewUpload(userId, file, guidance, false);
    }

    public ImageDtos.PreviewView previewUpload(long userId, MultipartFile file, String guidance, boolean restrictedSubmission) {
        String direction = normalizeGuidance(guidance);
        enter(userId);
        String temporaryKey = null;
        try {
            checkRate(userId);
            var stored = storage.store(file);
            temporaryKey = stored.key();
            return analyze(userId, storage.path(stored.key()), direction, restrictedSubmission);
        } catch (IOException | DataAccessException failure) {
            throw unavailable();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } finally {
            if (temporaryKey != null) storage.delete(temporaryKey);
            leave(userId);
        }
    }

    public ImageDtos.PreviewView previewDraft(long id, long userId, String guidance) {
        return previewDraft(id, userId, guidance, false);
    }

    public ImageDtos.PreviewView previewDraft(long id, long userId, String guidance, boolean restrictedSubmission) {
        ImageInfo image = images.selectById(id);
        if (image == null || image.getUserId() != userId) throw BusinessException.notFound();
        var user = users.selectById(userId);
        if (!ContentRating.canView(image.getContentRating(), user != null && Boolean.TRUE.equals(user.getShowRestricted()))) {
            throw BusinessException.notFound();
        }
        if (Boolean.TRUE.equals(image.getPublishRequested())) {
            throw new BusinessException(HttpStatus.CONFLICT, "仅个人仓库中的图片可以预览解释");
        }
        String direction = normalizeGuidance(guidance);
        enter(userId);
        try {
            checkRate(userId);
            return analyze(userId, storage.path(image.getStorageKey()), direction, restrictedSubmission);
        } catch (IOException | DataAccessException failure) {
            throw unavailable();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } finally {
            leave(userId);
        }
    }

    public VisionResult adopt(String token, long userId, Path file, String guidance, boolean enabled) {
        return adopt(token, userId, file, guidance, enabled, false);
    }

    public VisionResult adopt(String token, long userId, Path file, String guidance, boolean enabled, boolean restrictedSubmission) {
        if (!enabled) throw BusinessException.badRequest("关闭 AI 解释后不能采用预览结果");
        if (token == null || !token.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw invalidPreview();
        }
        try {
            String value = redis.opsForValue().get(KEY_PREFIX + token);
            if (value == null) throw invalidPreview();
            CachedPreview preview;
            try {
                preview = json.readValue(value, CachedPreview.class);
            } catch (IOException malformed) {
                throw invalidPreview();
            }
            if (preview.userId() != userId || preview.expiresAt() <= Instant.now().toEpochMilli()
                    || !POLICY_VERSION.equals(preview.policyVersion())
                    || preview.restrictedSubmission() != restrictedSubmission
                    || !Set.of("GENERAL", "RESTRICTED").contains(preview.contentRating() == null ? "" : preview.contentRating())
                    || !normalizeGuidance(guidance).equals(preview.guidance()) || !hash(file).equals(preview.fileHash())
                    || preview.description() == null || preview.description().isBlank()
                    || preview.tags() == null || preview.tags().isEmpty()) {
                throw invalidPreview();
            }
            return new VisionResult(true, preview.tags(), preview.description(), "", preview.provider(), null,
                    preview.contentRating(), false);
        } catch (IOException | DataAccessException failure) {
            throw unavailable();
        }
    }

    private ImageDtos.PreviewView analyze(long userId, Path file, String guidance, boolean restrictedSubmission) throws IOException, InterruptedException {
        VisionResult result = VisionClient.applyPublicationMode(vision.analyze(file, true, guidance, restrictedSubmission), restrictedSubmission);
        if (!result.safe()) {
            return new ImageDtos.PreviewView("", false, "", List.of(), result.provider(), result.reason(), null,
                    result.reviewFeedback() == null ? ReviewFeedback.legacy(result.reason()) : result.reviewFeedback(),
                    "GENERAL", result.reviewRequired());
        }
        if (result.reviewRequired() || !Set.of("GENERAL", "RESTRICTED").contains(
                result.contentRating() == null ? "" : result.contentRating())) throw new IOException("AI content classification invalid");
        String token = UUID.randomUUID().toString();
        Instant expiresAt = Instant.now().plus(LIFETIME);
        var cached = new CachedPreview(userId, hash(file), guidance, result.tags(), result.description(),
                result.provider(), expiresAt.toEpochMilli(), result.contentRating(), POLICY_VERSION, restrictedSubmission);
        redis.opsForValue().set(KEY_PREFIX + token, json.writeValueAsString(cached), LIFETIME);
        return new ImageDtos.PreviewView(token, true, result.description(), result.tags(), result.provider(), "", expiresAt,
                null, result.contentRating(), false);
    }

    private String normalizeGuidance(String guidance) {
        String value = guidance == null ? "" : guidance.strip();
        if (value.length() > 300) throw BusinessException.badRequest("AI 关键词最多 300 字");
        moderation.validate(value, "引导关键词");
        return value;
    }

    private void enter(long userId) {
        if (!activeUsers.add(userId)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "当前解释仍在生成，请等待完成");
        }
        if (!capacity.tryAcquire()) {
            activeUsers.remove(userId);
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "AI 预览繁忙，请稍后重试");
        }
    }

    private void leave(long userId) {
        activeUsers.remove(userId);
        capacity.release();
    }

    private void checkRate(long userId) {
        limiter.check("ai-preview:minute:" + userId, 6, 60);
        limiter.check("ai-preview:hour:" + userId, 20, 3600);
    }

    private String hash(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                for (int size; (size = input.read(buffer)) >= 0;) digest.update(buffer, 0, size);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private BusinessException invalidPreview() {
        return new BusinessException(HttpStatus.CONFLICT, "预览已过期或与当前图片、关键词不一致，请重新预览");
    }

    private BusinessException unavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "AI 预览暂不可用，请稍后重试或先保存到个人仓库");
    }

    private record CachedPreview(long userId, String fileHash, String guidance, List<String> tags,
                                  String description, String provider, long expiresAt, String contentRating, String policyVersion,
                                  boolean restrictedSubmission) { }
}
