package com.RateLimiter.RateLimiter_sb.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RateLimitStatusResponse {

    private String clientId;
    private long tokensRemaining;
    private long capacity;
    private long refillRatePerSecond;
    private boolean allowed;
    private String message;
}
