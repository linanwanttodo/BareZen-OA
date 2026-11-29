package com.linan.core.security;

import com.linan.system.monitor.OnlineUserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * TokenRevocationService 单元测试。
 *
 * <p>验证两类吊销语义：kick 时间戳写入（TTL 与令牌 24 小时生命周期一致）、
 * 当前令牌黑名单 + 在线表强制下线。管理端改密/重置/停用统一走该服务。</p>
 */
class TokenRevocationServiceTest {

    private static final String TEST_SECRET = "unit-test-secret-key-min-length-32-chars!!";

    @SuppressWarnings("unchecked")
    private TokenRevocationService newService(ValueOperations<String, Object> valueOps) {
        RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        return new TokenRevocationService(redisTemplate,
                new JwtUtil(TEST_SECRET, 86400000L),
                Mockito.mock(OnlineUserService.class));
    }

    @Test
    @DisplayName("kickAllTokensAfter 写入 token:kick:<userId>，TTL 24 小时")
    void kickWritesTimestampWithTtl() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        TokenRevocationService service = newService(valueOps);

        service.kickAllTokensAfter(7L, 123456789L);

        verify(valueOps).set(eq("token:kick:7"), eq(123456789L), eq(24L), eq(TimeUnit.HOURS));
    }

    @Test
    @DisplayName("userId 为空时不写任何 key")
    void kickSkipsNullUserId() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        TokenRevocationService service = newService(valueOps);

        service.kickAllTokensAfter(null, System.currentTimeMillis());

        verifyNoInteractions(valueOps);
    }

    @Test
    @DisplayName("Bearer 令牌：写黑名单并强制下线")
    void revokeBlacklistsTokenAndForcesLogout() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        OnlineUserService onlineUserService = Mockito.mock(OnlineUserService.class);
        TokenRevocationService service = new TokenRevocationService(redisTemplate,
                new JwtUtil(TEST_SECRET, 86400000L), onlineUserService);

        service.revokeCurrentToken("Bearer abc.def.gh");

        verify(valueOps).set(anyString(), eq("invalidated"), eq(24L), eq(TimeUnit.HOURS));
        verify(onlineUserService).forceLogout("abc.def.gh");
    }

    @Test
    @DisplayName("无请求上下文且无 Bearer 头时不做任何吊销")
    void revokeSkipsWithoutToken() {
        @SuppressWarnings("unchecked")
        ValueOperations<String, Object> valueOps = mock(ValueOperations.class);
        OnlineUserService onlineUserService = Mockito.mock(OnlineUserService.class);
        RedisTemplate<String, Object> redisTemplate = mock(RedisTemplate.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        TokenRevocationService service = new TokenRevocationService(redisTemplate,
                new JwtUtil(TEST_SECRET, 86400000L), onlineUserService);

        service.revokeCurrentToken("not-bearer");

        verifyNoInteractions(valueOps);
        verify(onlineUserService, never()).forceLogout(anyString());
    }
}
