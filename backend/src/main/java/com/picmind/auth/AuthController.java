package com.picmind.auth;

import com.picmind.common.ApiResponse;
import com.picmind.entity.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final VerificationService verification;
    private final SessionService sessions;
    private final RateLimiter limiter;

    public AuthController(AuthService auth, VerificationService verification, SessionService sessions, RateLimiter limiter) {
        this.auth = auth;
        this.verification = verification;
        this.sessions = sessions;
        this.limiter = limiter;
    }

    @PostMapping("/code")
    public ApiResponse<Void> sendCode(@Valid @RequestBody AuthDtos.SendCode input, HttpServletRequest request) {
        verification.send(input.email(), request.getRemoteAddr());
        return ApiResponse.ok(null);
    }

    @PostMapping("/register")
    public ApiResponse<Void> register(@Valid @RequestBody AuthDtos.Register input, HttpServletRequest request) {
        limiter.check("register:" + request.getRemoteAddr(), 10, 300);
        auth.register(input);
        return ApiResponse.ok(null);
    }

    @PostMapping("/login")
    public ApiResponse<AuthDtos.UserView> login(@Valid @RequestBody AuthDtos.Login input,
                                               HttpServletRequest request, HttpServletResponse response) {
        limiter.check("login:ip:" + request.getRemoteAddr(), 30, 300);
        limiter.check("login:email:" + input.email(), 10, 300);
        User user = auth.login(input);
        sessions.create(user.getId(), request, response);
        return ApiResponse.ok(AuthDtos.UserView.of(user));
    }

    @GetMapping("/me")
    public ApiResponse<AuthDtos.UserView> me(@RequestAttribute long userId) {
        return ApiResponse.ok(AuthDtos.UserView.of(auth.requireUser(userId)));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        sessions.logout(request, response);
        return ApiResponse.ok(null);
    }
}
