package com.ledgerlens.security;

import com.ledgerlens.config.DemoRateLimitProperties;
import com.ledgerlens.security.DemoRateLimiter.RateDecision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Enforces per-IP rate limits on uploads and mutating AI/validation/review endpoints for the public showcase.
 */
@Component
@ConditionalOnProperty(name = "app.rate-limit.enabled", havingValue = "true", matchIfMissing = true)
public class DemoRateLimitFilter extends OncePerRequestFilter {

    private final DemoRateLimiter limiter;

    public DemoRateLimitFilter(DemoRateLimitProperties properties) {
        this.limiter = new DemoRateLimiter(properties);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String method = request.getMethod();
        String path = request.getRequestURI();

        boolean isUpload = "POST".equalsIgnoreCase(method) && "/api/v1/invoices/upload".equals(path);
        boolean isExpensiveOp = ("POST".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method))
                && (path.startsWith("/api/v1/invoices/") || path.startsWith("/api/v1/reviews/"));

        if (isUpload || isExpensiveOp) {
            RateDecision decision = limiter.tryConsume(resolveClientIp(request), isUpload);
            if (!decision.allowed()) {
                response.setStatus(429);
                response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                String msg = isUpload
                        ? "Demo upload limit reached. Please try again later."
                        : "Demo rate limit reached. Please wait a moment and retry.";
                response.getWriter().write("{\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"" + msg + "\"}}");
                return;
            }
        }

        chain.doFilter(request, response);
    }

    private String resolveClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        return request.getRemoteAddr();
    }
}
