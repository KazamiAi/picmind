package com.picmind.interaction;

import com.picmind.auth.RateLimiter;
import com.picmind.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/images/{imageId}")
public class InteractionController {
    private final InteractionService interactions;
    private final RateLimiter limiter;

    public InteractionController(InteractionService interactions, RateLimiter limiter) {
        this.interactions = interactions;
        this.limiter = limiter;
    }

    @PutMapping("/like")
    public ApiResponse<InteractionDtos.LikeView> like(@PathVariable long imageId, @RequestAttribute long userId) {
        limiter.check("like:" + userId, 120, 60);
        return ApiResponse.ok(interactions.setLike(imageId, userId, true));
    }

    @DeleteMapping("/like")
    public ApiResponse<InteractionDtos.LikeView> unlike(@PathVariable long imageId, @RequestAttribute long userId) {
        limiter.check("like:" + userId, 120, 60);
        return ApiResponse.ok(interactions.setLike(imageId, userId, false));
    }

    @GetMapping("/comments")
    public ApiResponse<List<InteractionDtos.CommentView>> comments(@PathVariable long imageId,
                                                                  @RequestAttribute long userId,
                                                                  @RequestParam(defaultValue = "0") @Min(0) long afterId) {
        return ApiResponse.ok(interactions.comments(imageId, afterId, userId));
    }

    @PostMapping("/comments")
    public ApiResponse<InteractionDtos.CommentView> comment(@PathVariable long imageId, @RequestAttribute long userId,
                                                            @Valid @RequestBody InteractionDtos.CommentInput input) {
        limiter.check("comment:" + userId, 10, 60);
        return ApiResponse.ok(interactions.comment(imageId, userId, input.content()));
    }
}
