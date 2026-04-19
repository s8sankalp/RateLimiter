package com.RateLimiter.RateLimiter_sb.controller;

import com.RateLimiter.RateLimiter_sb.config.RateLimiterProperties;
import com.RateLimiter.RateLimiter_sb.dto.RateLimitStatusResponse;
import com.RateLimiter.RateLimiter_sb.services.RedisTokenBucketService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for inspecting and testing the rate limiter.
 */
@Slf4j
@RestController
@RequestMapping("/api/rate-limit")
@RequiredArgsConstructor
public class RateLimiterController {

    private final RedisTokenBucketService redisTokenBucketService;
    private final RateLimiterProperties rateLimiterProperties;

    /**
     * Returns the current token count for a given client without consuming a token.
     *
     * <p>If no {@code clientId} query param is provided, the caller's remote IP is used.
     *
     * @param clientId  optional client identifier to query
     * @param request   the HTTP request (used to resolve IP if clientId is absent)
     * @return a {@link RateLimitStatusResponse} with current token state
     */
    @GetMapping("/status")
    public ResponseEntity<RateLimitStatusResponse> getStatus(
            @RequestParam(required = false) String clientId,
            HttpServletRequest request) {

        String resolvedClientId = (clientId != null && !clientId.isBlank())
                ? clientId.trim()
                : request.getRemoteAddr();

        long tokens = redisTokenBucketService.getTokenCount(resolvedClientId);

        RateLimitStatusResponse statusResponse = RateLimitStatusResponse.builder()
                .clientId(resolvedClientId)
                .tokensRemaining(tokens)
                .capacity(rateLimiterProperties.getCapacity())
                .refillRatePerSecond(rateLimiterProperties.getRefillRate())
                .allowed(tokens > 0)
                .message(tokens > 0
                        ? "Requests are currently permitted."
                        : "Rate limit exhausted. Tokens will refill shortly.")
                .build();

        log.debug("Status check for clientId=[{}]: {} token(s) remaining", resolvedClientId, tokens);
        return ResponseEntity.ok(statusResponse);
    }
}
