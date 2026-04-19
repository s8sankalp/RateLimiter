package com.RateLimiter.RateLimiter_sb.services;

import com.RateLimiter.RateLimiter_sb.config.RateLimiterProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RedisTokenBucketServiceTest {

    @Mock
    private JedisPool jedisPool;

    @Mock
    private Jedis jedis;

    @Mock
    private RateLimiterProperties rateLimiterProperties;

    @InjectMocks
    private RedisTokenBucketService redisTokenBucketService;

    private static final String CLIENT_ID = "test-client";

    @BeforeEach
    void setUp() {
        lenient().when(jedisPool.getResource()).thenReturn(jedis);
        lenient().when(rateLimiterProperties.getCapacity()).thenReturn(10L);
        lenient().when(rateLimiterProperties.getRefillRate()).thenReturn(5L);
    }

    @Test
    @DisplayName("isAllowed() — first request initialises bucket and allows the request")
    void isAllowed_firstRequest_initialisesBucketAndAllows() {
        // First request: no lastRefill record in Redis → bucket initialised to full
        when(jedis.get("rate_limiter:last_refill:" + CLIENT_ID)).thenReturn(null);
        when(jedis.get("rate_limiter:tokens:" + CLIENT_ID)).thenReturn("10");

        boolean result = redisTokenBucketService.isAllowed(CLIENT_ID);

        assertThat(result).isTrue();
        // Token should be decremented
        verify(jedis).set("rate_limiter:tokens:" + CLIENT_ID, "9");
    }

    @Test
    @DisplayName("isAllowed() — allows request when tokens are available")
    void isAllowed_tokensAvailable_allowsRequest() {
        when(jedis.get("rate_limiter:last_refill:" + CLIENT_ID))
                .thenReturn(String.valueOf(System.currentTimeMillis() / 1000));
        when(jedis.get("rate_limiter:tokens:" + CLIENT_ID)).thenReturn("5");

        boolean result = redisTokenBucketService.isAllowed(CLIENT_ID);

        assertThat(result).isTrue();
        verify(jedis).set("rate_limiter:tokens:" + CLIENT_ID, "4");
    }

    @Test
    @DisplayName("isAllowed() — denies request when token bucket is empty")
    void isAllowed_noTokensLeft_deniesRequest() {
        when(jedis.get("rate_limiter:last_refill:" + CLIENT_ID))
                .thenReturn(String.valueOf(System.currentTimeMillis() / 1000));
        when(jedis.get("rate_limiter:tokens:" + CLIENT_ID)).thenReturn("0");

        boolean result = redisTokenBucketService.isAllowed(CLIENT_ID);

        assertThat(result).isFalse();
        // No token should be decremented when bucket is empty
        verify(jedis, never()).set(eq("rate_limiter:tokens:" + CLIENT_ID), anyString());
    }

    @Test
    @DisplayName("isAllowed() — fails open when Redis is unreachable")
    void isAllowed_redisError_failsOpen() {
        when(jedisPool.getResource()).thenThrow(new RuntimeException("Connection refused"));

        boolean result = redisTokenBucketService.isAllowed(CLIENT_ID);

        // Fail-open policy: allow requests when Redis is down
        assertThat(result).isTrue();
    }

    @Test
    @DisplayName("getTokenCount() — returns current token count without consuming")
    void getTokenCount_returnsCurrentCount() {
        when(jedis.get("rate_limiter:last_refill:" + CLIENT_ID))
                .thenReturn(String.valueOf(System.currentTimeMillis() / 1000));
        when(jedis.get("rate_limiter:tokens:" + CLIENT_ID)).thenReturn("7");

        long tokens = redisTokenBucketService.getTokenCount(CLIENT_ID);

        assertThat(tokens).isEqualTo(7L);
        // getTokenCount must NOT decrement tokens
        verify(jedis, never()).set(eq("rate_limiter:tokens:" + CLIENT_ID), eq("6"));
    }

    @Test
    @DisplayName("getTokenCount() — returns capacity when client has no Redis entry yet")
    void getTokenCount_noEntry_returnsCapacity() {
        when(jedis.get("rate_limiter:last_refill:" + CLIENT_ID)).thenReturn(null);
        // After init, tokenKey is set; subsequent get returns null (simulating the initial state)
        when(jedis.get("rate_limiter:tokens:" + CLIENT_ID)).thenReturn(null);

        long tokens = redisTokenBucketService.getTokenCount(CLIENT_ID);

        assertThat(tokens).isEqualTo(10L); // falls back to configured capacity
    }
}
