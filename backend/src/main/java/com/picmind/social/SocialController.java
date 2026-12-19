package com.picmind.social;

import com.picmind.auth.RateLimiter;
import com.picmind.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/social")
public class SocialController {
    private final SocialService social;
    private final RateLimiter limiter;

    public SocialController(SocialService social, RateLimiter limiter) {
        this.social = social;
        this.limiter = limiter;
    }

    @GetMapping("/users")
    public ApiResponse<SocialDtos.PageView<SocialDtos.UserView>> users(@RequestAttribute long userId,
            @RequestParam(defaultValue = "") @Size(max = 100) String query,
            @RequestParam(defaultValue = "1") @Min(1) @Max(10000) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        return ApiResponse.ok(social.users(userId, "all", query, page, size));
    }

    @GetMapping("/users/{id}")
    public ApiResponse<SocialDtos.UserView> profile(@RequestAttribute long userId, @PathVariable long id) {
        return ApiResponse.ok(social.profile(userId, id));
    }

    @PutMapping("/users/{id}/follow")
    public ApiResponse<SocialDtos.UserView> follow(@RequestAttribute long userId, @PathVariable long id) {
        limiter.check("follow:" + userId, 60, 60);
        return ApiResponse.ok(social.follow(userId, id, true));
    }

    @DeleteMapping("/users/{id}/follow")
    public ApiResponse<SocialDtos.UserView> unfollow(@RequestAttribute long userId, @PathVariable long id) {
        limiter.check("follow:" + userId, 60, 60);
        return ApiResponse.ok(social.follow(userId, id, false));
    }

    @GetMapping({"/following", "/followers", "/friends"})
    public ApiResponse<SocialDtos.PageView<SocialDtos.UserView>> relations(@RequestAttribute long userId,
            jakarta.servlet.http.HttpServletRequest request,
            @RequestParam(defaultValue = "1") @Min(1) @Max(10000) long page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) long size) {
        String kind = request.getRequestURI().substring(request.getRequestURI().lastIndexOf('/') + 1);
        return ApiResponse.ok(social.users(userId, kind, "", page, size));
    }

    @GetMapping("/conversations")
    public ApiResponse<List<SocialDtos.ConversationView>> conversations(@RequestAttribute long userId) {
        return ApiResponse.ok(social.conversations(userId));
    }

    @GetMapping("/messages/{peerId}")
    public ApiResponse<List<SocialDtos.MessageView>> messages(@RequestAttribute long userId, @PathVariable long peerId,
            @RequestParam(defaultValue = "0") @Min(0) long afterId) {
        return ApiResponse.ok(social.messages(userId, peerId, afterId));
    }

    @PostMapping("/messages/{peerId}")
    public ApiResponse<SocialDtos.MessageView> send(@RequestAttribute long userId, @PathVariable long peerId,
            @Valid @RequestBody SocialDtos.MessageInput input) {
        limiter.check("message:" + userId, 30, 60);
        return ApiResponse.ok(social.send(userId, peerId, input.content()));
    }

    @PutMapping("/messages/{peerId}/read")
    public ApiResponse<SocialDtos.ReadView> read(@RequestAttribute long userId, @PathVariable long peerId,
            @Valid @RequestBody SocialDtos.ReadInput input) {
        limiter.check("message-read:" + userId, 120, 60);
        return ApiResponse.ok(social.read(userId, peerId, input.throughId()));
    }

    @GetMapping("/unread")
    public ApiResponse<SocialDtos.UnreadView> unread(@RequestAttribute long userId) {
        return ApiResponse.ok(social.unread(userId));
    }
}
