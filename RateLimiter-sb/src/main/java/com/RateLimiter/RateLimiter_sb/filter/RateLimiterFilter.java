package com.RateLimiter.RateLimiter_sb.filter;

import com.RateLimiter.RateLimiter_sb.dto.ErrorResponse;
import com.RateLimiter.RateLimiter_sb.services.RedisTokenBucketService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;

/**
 * Servlet filter that enforces the token bucket rate limit on every incoming HTTP request.
 *
 * <p>Client identity is resolved in order:
 * <ol>
 *   <li>{@code X-Client-Id} request header (explicitly set by caller)</li>
 *   <li>{@code X-Forwarded-For} header (set by proxies/load balancers)</li>
 *   <li>Remote IP address of the TCP connection</li>
 * </ol>
 *
 * <p>Requests that exceed the configured limit receive an HTTP 429 response with a JSON body.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimiterFilter extends OncePerRequestFilter {

    private final RedisTokenBucketService redisTokenBucketService;

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .registerModule(new JavaTimeModule());

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String clientId = resolveClientId(request);
        boolean allowed = redisTokenBucketService.isAllowed(clientId);

        if (!allowed) {
            log.warn("Rate limit exceeded — clientId=[{}] path=[{}]", clientId, request.getRequestURI());
            sendRateLimitExceededResponse(response, clientId);
            return;
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Extracts a stable client identifier from the request.
     */
    private String resolveClientId(HttpServletRequest request) {
        // 1. Explicit client ID header
        String clientId = request.getHeader("X-Client-Id");
        if (clientId != null && !clientId.isBlank()) {
            return clientId.trim();
        }

        // 2. X-Forwarded-For (may contain CSV of IPs; take the first one)
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }

        // 3. Direct remote address
        return request.getRemoteAddr();
    }

    private void sendRateLimitExceededResponse(HttpServletResponse response, String clientId)
            throws IOException {

        ErrorResponse errorResponse = ErrorResponse.builder()
                .timestamp(Instant.now())
                .status(HttpStatus.TOO_MANY_REQUESTS.value())
                .error("Too Many Requests")
                .message("Rate limit exceeded. Please slow down and try again later.")
                .clientId(clientId)
                .build();

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(OBJECT_MAPPER.writeValueAsString(errorResponse));
    }
}
