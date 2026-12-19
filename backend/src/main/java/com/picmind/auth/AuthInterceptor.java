package com.picmind.auth;

import com.picmind.common.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

@Component
public class AuthInterceptor implements HandlerInterceptor {
    private static final Set<String> PUBLIC = Set.of("/api/auth/code", "/api/auth/register", "/api/auth/login");
    private final SessionService sessions;
    private final String allowedOrigin;

    public AuthInterceptor(SessionService sessions, @Value("${picmind.allowed-origin}") String allowedOrigin) {
        this.sessions = sessions;
        this.allowedOrigin = allowedOrigin;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "private, no-store");
        // Completion of an already authenticated SSE response is an ASYNC dispatch.
        // Its headers are committed; EventHub has already checked session expiry before closing it.
        if (request.getDispatcherType() == DispatcherType.ASYNC
                && "/api/events".equals(request.getRequestURI()) && request.getAttribute("userId") != null) {
            return true;
        }
        if ("OPTIONS".equals(request.getMethod())) {
            return true;
        }
        if (!Set.of("GET", "HEAD").contains(request.getMethod())) {
            String origin = request.getHeader("Origin");
            if (!"PicMind".equals(request.getHeader("X-Requested-With"))
                    || (origin != null && !allowedOrigin.equals(origin))) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "请求来源校验失败");
            }
        }
        if (PUBLIC.contains(request.getRequestURI()) && "POST".equals(request.getMethod())) {
            return true;
        }
        Long userId = sessions.resolve(request);
        if (userId == null) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        request.setAttribute("userId", userId);
        return true;
    }
}
