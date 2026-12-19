package com.picmind.user;

import com.picmind.auth.AuthDtos;
import com.picmind.auth.RateLimiter;
import com.picmind.common.ApiResponse;
import com.picmind.common.BusinessException;
import com.picmind.entity.User;
import com.picmind.image.ImageDtos;
import com.picmind.image.ImageFilters;
import com.picmind.image.ImageService;
import com.picmind.storage.FileStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/users")
public class ProfileController {
    private final ProfileService profiles;
    private final ImageService images;
    private final FileStorage storage;
    private final RateLimiter limiter;

    public ProfileController(ProfileService profiles, ImageService images, FileStorage storage, RateLimiter limiter) {
        this.profiles = profiles;
        this.images = images;
        this.storage = storage;
        this.limiter = limiter;
    }

    @GetMapping("/{id}")
    public ApiResponse<ProfileDtos.ProfileView> profile(@PathVariable long id, @RequestAttribute long userId) {
        return ApiResponse.ok(profiles.profile(id, userId));
    }

    @PutMapping("/me")
    public ApiResponse<AuthDtos.UserView> update(@RequestAttribute long userId,
                                                @Valid @RequestBody ProfileDtos.UpdateProfile input) {
        limiter.check("profile:" + userId, 20, 60);
        return ApiResponse.ok(profiles.update(userId, input));
    }

    @GetMapping("/me/content-preferences")
    public ApiResponse<ProfileDtos.ContentPreferences> contentPreferences(@RequestAttribute long userId) {
        return ApiResponse.ok(profiles.contentPreferences(userId));
    }

    @PutMapping("/me/content-preferences")
    public ApiResponse<ProfileDtos.ContentPreferences> contentPreferences(@RequestAttribute long userId,
            @Valid @RequestBody ProfileDtos.UpdateContentPreferences input) {
        limiter.check("content-preferences:" + userId, 30, 60);
        return ApiResponse.ok(profiles.updateContentPreferences(userId, input));
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AuthDtos.UserView> avatar(@RequestAttribute long userId, @RequestParam MultipartFile file,
            @RequestParam int x, @RequestParam int y, @RequestParam int cropSize,
            @RequestParam(defaultValue = "256") int outputSize) throws IOException {
        limiter.check("avatar:" + userId, 10, 300);
        return ApiResponse.ok(profiles.avatar(userId, file, x, y, cropSize, outputSize));
    }

    @GetMapping("/{id}/avatar")
    public ResponseEntity<Resource> avatarFile(@PathVariable long id) {
        User user = profiles.requireUser(id);
        if (user.getAvatarKey() == null || user.getAvatarKey().isBlank()) throw BusinessException.notFound();
        Resource resource = new FileSystemResource(storage.path(user.getAvatarKey()));
        if (!resource.exists()) throw BusinessException.notFound();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(resource);
    }

    @GetMapping("/{id}/images")
    public ApiResponse<ImageDtos.PageView<ImageDtos.ImageView>> images(@PathVariable long id, @RequestAttribute long userId,
            @RequestParam(defaultValue = "all") String collection,
            @RequestParam(defaultValue = "false") boolean grouped,
            @RequestParam(defaultValue = "1") @Min(1) @Max(10000) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        profiles.requireUser(id);
        return ApiResponse.ok(images.list(userId, false, "", page, size, id, collection, ImageFilters.defaults(), grouped));
    }
}
