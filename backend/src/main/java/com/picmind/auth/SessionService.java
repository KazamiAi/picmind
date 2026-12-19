package com.picmind.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;

@Service
public class SessionService {
    public static final String COOKIE_NAME = "PICMIND_SESSION";
    private static final Duration TTL = Duration.ofHours(12);
    private final StringRedisTemplate redis;
    private final boolean secure;
    private final SecureRandom random = new SecureRandom();

    public SessionService(StringRedisTemplate redis, @Value("${picmind.cookie-secure}") boolean secure) {
        this.redis = redis;
        this.secure = secure;
    }

    public void create(long userId, HttpServletRequest request, HttpServletResponse response) {
        logout(request, response);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set("session:" + token, Long.toString(userId), TTL);
        setCookie(response, token, TTL);
    }

    public Long resolve(HttpServletRequest request) {
        String token = token(request);
        if (token == null) {
            return null;
        }
        return resolveToken(token);
    }

    public void logout(HttpServletRequest request, HttpServletResponse response) {
        String token = token(request);
        if (token != null) {
            redis.delete("session:" + token);
        }
        setCookie(response, "", Duration.ZERO);
    }

    public Long resolveToken(String token) {
        String userId = redis.opsForValue().get("session:" + token);
        return userId == null ? null : Long.valueOf(userId);
    }

    public String token(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        return Arrays.stream(request.getCookies()).filter(cookie -> COOKIE_NAME.equals(cookie.getName()))
                .map(Cookie::getValue).filter(value -> value.matches("[A-Za-z0-9_-]{43}"))
                .findFirst().orElse(null);
    }

    private void setCookie(HttpServletResponse response, String token, Duration age) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true).secure(secure).sameSite("Lax").path("/api").maxAge(age).build().toString());
    }
}
