package com.picmind.admin;

import com.picmind.auth.RateLimiter;
import com.picmind.common.ApiResponse;
import com.picmind.common.BusinessException;
import com.picmind.image.ImageDtos;
import com.picmind.storage.FileStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/images")
public class AdminController {
    private final AdminService admin;
    private final FileStorage storage;
    private final RateLimiter limiter;

    public AdminController(AdminService admin, FileStorage storage, RateLimiter limiter) {
        this.admin = admin;
        this.storage = storage;
        this.limiter = limiter;
    }

    @GetMapping
    public ApiResponse<ImageDtos.PageView<AdminDtos.AdminImage>> list(
            @RequestAttribute long userId, @RequestParam(defaultValue = "all") String status,
            @RequestParam(defaultValue = "all") String rating, @RequestParam(defaultValue = "") @Size(max = 100) String query,
            @RequestParam(defaultValue = "1") @Min(1) @Max(10000) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        return ApiResponse.ok(admin.list(userId, status, rating, query, page, size));
    }

    @GetMapping("/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable long id, @RequestAttribute long userId) {
        var image = admin.reviewableImage(id, userId);
        Resource resource = new FileSystemResource(storage.path(image.getStorageKey()));
        if (!resource.exists()) throw BusinessException.notFound();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.getContentType()))
                .header("Cache-Control", "private, no-store").header("Vary", "Cookie")
                .header("Content-Disposition", "inline; filename=\"review-" + id + "\"").body(resource);
    }

    @PostMapping("/{id}/review")
    public ApiResponse<AdminDtos.AdminImage> review(@PathVariable long id, @RequestAttribute long userId,
                                                   @Valid @RequestBody AdminDtos.ReviewInput input) {
        limiter.check("admin-review:" + userId, 120, 60);
        return ApiResponse.ok(admin.review(id, userId, input));
    }
}
