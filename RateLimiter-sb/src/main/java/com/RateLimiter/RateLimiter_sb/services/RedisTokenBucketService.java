package com.RateLimiter.RateLimiter_sb.services;

import com.RateLimiter.RateLimiter_sb.config.RateLimiterProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import java.time.Instant;

@Slf4j
@Service
@RequiredArgsConstructor
public class RedisTokenBucketService {

    private final JedisPool jedisPool;
    private final RateLimiterProperties rateLimiterProperties;
    private static final String TOKENS_KEY_PREFIX = "rate_limiter:tokens:";
    private static final String LAST_REFILL_KEY_PREFIX = "rate_limiter:last_refill:";

    public boolean isAllowed(String clientId) {
        String tokenKey = TOKENS_KEY_PREFIX + clientId;
        try (Jedis jedis = jedisPool.getResource()) {
            refillTokens(clientId, jedis);
            String tokenStr = jedis.get(tokenKey);
            long currentTokens = tokenStr != null
                    ? Long.parseLong(tokenStr)
                    : rateLimiterProperties.getCapacity();
            if (currentTokens <= 0) {
                log.warn("Rate limit exceeded for client [{}]", clientId);
                return false;
            } else {
                jedis.set(tokenKey, String.valueOf(currentTokens - 1));
                log.debug("Request allowed for client [{}] — {} token(s) remaining", clientId, currentTokens - 1);
                return true;
            }
        } catch (Exception e) {
            log.error("Redis error for client [{}]: {}", clientId, e.getMessage());
            return true; // Fail open if Redis is unreachable
        }
    }

    private void refillTokens(String clientId, Jedis jedis) {
        String lastRefillKey = LAST_REFILL_KEY_PREFIX + clientId;
        String tokenKey = TOKENS_KEY_PREFIX + clientId;

        long now = Instant.now().getEpochSecond();
        long capacity = rateLimiterProperties.getCapacity();
        long refillRate = rateLimiterProperties.getRefillRate();

        String lastRefillStr = jedis.get(lastRefillKey);
        if (lastRefillStr == null) {
            // First request — initialize bucket to full
            jedis.set(tokenKey, String.valueOf(capacity));
            jedis.set(lastRefillKey, String.valueOf(now));
            return;
        }

        long lastRefill = Long.parseLong(lastRefillStr);
        long elapsed = now - lastRefill;
        long tokensToAdd = elapsed * refillRate;

        if (tokensToAdd > 0) {
            String currentStr = jedis.get(tokenKey);
            long current = currentStr != null ? Long.parseLong(currentStr) : 0;
            long refilled = Math.min(capacity, current + tokensToAdd);
            jedis.set(tokenKey, String.valueOf(refilled));
            jedis.set(lastRefillKey, String.valueOf(now));
        }
    }

    /**
     * Returns the current token count for the given client without consuming a token.
     * Triggers a refill calculation first so the returned value is accurate.
     *
     * @param clientId the client identifier
     * @return number of tokens currently available (0 if bucket is empty or client is unknown)
     */
    public long getTokenCount(String clientId) {
        String tokenKey = TOKENS_KEY_PREFIX + clientId;
        try (Jedis jedis = jedisPool.getResource()) {
            refillTokens(clientId, jedis);
            String tokenStr = jedis.get(tokenKey);
            return tokenStr != null
                    ? Long.parseLong(tokenStr)
                    : rateLimiterProperties.getCapacity();
        } catch (Exception e) {
            log.error("Redis error fetching token count for client [{}]: {}", clientId, e.getMessage());
            return -1; // Indicate unavailability
        }
    }
}
