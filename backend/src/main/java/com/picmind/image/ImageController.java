package com.picmind.image;

import com.picmind.auth.RateLimiter;
import com.picmind.common.ApiResponse;
import com.picmind.entity.ImageInfo;
import com.picmind.storage.FileStorage;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/images")
public class ImageController {
    private final ImageService images;
    private final FileStorage storage;
    private final RateLimiter limiter;
    private final AiPreviewService previews;

    public ImageController(ImageService images, FileStorage storage, RateLimiter limiter, AiPreviewService previews) {
        this.images = images;
        this.storage = storage;
        this.limiter = limiter;
        this.previews = previews;
    }

    @GetMapping
    public ApiResponse<ImageDtos.PageView<ImageDtos.ImageView>> list(
            @RequestAttribute long userId, @RequestParam(defaultValue = "false") boolean mine,
            @RequestParam(defaultValue = "") @Size(max = 100) String query,
            @RequestParam(defaultValue = "all") String collection,
            @RequestParam(defaultValue = "latest") String sort,
            @RequestParam(defaultValue = "all") String period,
            @RequestParam(defaultValue = "all") String orientation,
            @RequestParam(defaultValue = "all") String explanation,
            @RequestParam(defaultValue = "all") String rating,
            @RequestParam(defaultValue = "false") boolean grouped,
            @RequestParam(defaultValue = "1") @Min(1) @Max(10000) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        return ApiResponse.ok(images.list(userId, mine, query, page, size, null, collection,
                new ImageFilters(sort, period, orientation, explanation, rating), grouped));
    }

    @PostMapping(value = "/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImageDtos.BatchUploadView> uploadBatch(@RequestAttribute long userId,
            @RequestPart("files") List<MultipartFile> files,
            @Valid @RequestPart("metadata") ImageDtos.BatchUploadInput metadata) throws IOException {
        limiter.check("upload:" + userId, 20, 3600);
        return ApiResponse.ok(images.uploadBatch(userId, files, metadata));
    }

    @GetMapping("/{id}/publication")
    public ApiResponse<List<ImageDtos.ImageView>> publication(@PathVariable long id, @RequestAttribute long userId) {
        return ApiResponse.ok(images.publication(id, userId));
    }

    @PostMapping("/{id}/publication/publish")
    public ApiResponse<ImageDtos.BatchUploadView> publishPublication(@PathVariable long id,
            @RequestAttribute long userId, @Valid @RequestBody ImageDtos.PublicationPublishInput input) {
        limiter.check("publish:" + userId, 20, 3600);
        return ApiResponse.ok(images.publishPublication(id, userId, input));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImageDtos.ImageView> upload(@RequestAttribute long userId, @RequestParam String title,
                                                  @RequestParam(defaultValue = "") String description,
                                                  @RequestParam(defaultValue = "PUBLISH") String disposition,
                                                  @RequestParam(defaultValue = "true") boolean generateAiDescription,
                                                  @RequestParam(defaultValue = "") String aiGuidance,
                                                  @RequestParam(defaultValue = "") @Size(max = 36) String aiPreviewToken,
                                                  @RequestParam(defaultValue = "false") boolean restrictedSubmission,
                                                  @RequestParam MultipartFile file) throws IOException {
        limiter.check("upload:" + userId, 20, 3600);
        return ApiResponse.ok(images.upload(userId, title, description, file, disposition, generateAiDescription,
                aiGuidance, aiPreviewToken, restrictedSubmission));
    }

    @PostMapping(value = "/ai-preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImageDtos.PreviewView> previewUpload(@RequestAttribute long userId,
                                                           @RequestParam(defaultValue = "") @Size(max = 300) String aiGuidance,
                                                           @RequestParam(defaultValue = "false") boolean restrictedSubmission,
                                                           @RequestParam MultipartFile file) {
        return ApiResponse.ok(previews.previewUpload(userId, file, aiGuidance, restrictedSubmission));
    }

    @PostMapping("/{id}/ai-preview")
    public ApiResponse<ImageDtos.PreviewView> previewDraft(@PathVariable long id, @RequestAttribute long userId,
                                                          @Valid @RequestBody ImageDtos.PreviewInput input) {
        return ApiResponse.ok(previews.previewDraft(id, userId, input.aiGuidance(), input.restrictedSubmission()));
    }

    @GetMapping("/{id}")
    public ApiResponse<ImageDtos.ImageView> detail(@PathVariable long id, @RequestAttribute long userId) {
        return ApiResponse.ok(images.detail(id, userId));
    }

    @PutMapping("/{id}/text")
    public ApiResponse<ImageDtos.ImageView> updateText(@PathVariable long id, @RequestAttribute long userId,
                                                       @Valid @RequestBody ImageDtos.TextInput input) {
        limiter.check("image-text:" + userId, 30, 60);
        return ApiResponse.ok(images.updateText(id, userId, input));
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable long id, @RequestAttribute long userId) {
        ImageInfo image = images.requireVisible(id, userId);
        Resource resource = new FileSystemResource(storage.path(image.getStorageKey()));
        if (!resource.exists()) {
            throw com.picmind.common.BusinessException.notFound();
        }
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.getContentType()))
                .header("Cache-Control", "private, no-store").header("Vary", "Cookie")
                .header("Content-Disposition", "inline; filename=\"image-" + id + "\"").body(resource);
    }

    @PutMapping("/{id}/draft")
    public ApiResponse<ImageDtos.ImageView> updateDraft(@PathVariable long id, @RequestAttribute long userId,
                                                       @Valid @RequestBody ImageDtos.DraftInput input) {
        limiter.check("image-text:" + userId, 30, 60);
        return ApiResponse.ok(images.updateDraft(id, userId, input));
    }

    @PostMapping("/{id}/publish")
    public ApiResponse<ImageDtos.ImageView> publish(@PathVariable long id, @RequestAttribute long userId,
                                                   @Valid @RequestBody ImageDtos.DraftInput input) {
        limiter.check("publish:" + userId, 20, 3600);
        return ApiResponse.ok(images.publish(id, userId, input));
    }

    @PostMapping("/{id}/revise")
    public ApiResponse<ImageDtos.ImageView> revise(@PathVariable long id, @RequestAttribute long userId) {
        limiter.check("image-revise:" + userId, 30, 60);
        return ApiResponse.ok(images.revise(id, userId));
    }

    @PostMapping(value = "/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ImageDtos.ImageView> replaceFile(@PathVariable long id, @RequestAttribute long userId,
                                                        @RequestParam MultipartFile file) throws IOException {
        limiter.check("image-replace:" + userId, 10, 300);
        return ApiResponse.ok(images.replaceFile(id, userId, file));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable long id, @RequestAttribute long userId) {
        images.delete(id, userId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/{id}/retry")
    public ApiResponse<Void> retry(@PathVariable long id, @RequestAttribute long userId) {
        limiter.check("retry:" + userId, 5, 300);
        images.retry(id, userId);
        return ApiResponse.ok(null);
    }
}
