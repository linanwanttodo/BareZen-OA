package com.linan.web.websocket;

import com.linan.core.security.JwtUtil;
import com.linan.core.security.TokenRevocationService;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.socket.WebSocketHandler;

import java.util.Date;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * WebSocket 握手 kick 校验测试。
 *
 * <p>改密/停用/强制下线后（token:kick 时间戳晚于令牌签发时间），
 * 旧 token 不允许再建立 WS 连接收推送，判定与 AuthInterceptor 共用同一实现。</p>
 */
@ExtendWith(MockitoExtension.class)
class WebSocketAuthInterceptorTest {

    @Mock
    private JwtUtil jwtUtil;

    @Mock
    private RedisTemplate<String, Object> redisTemplate;

    @Mock
    private TokenRevocationService tokenRevocationService;

    private WebSocketAuthInterceptor interceptor;

    @BeforeEach
    void setUp() {
        org.springframework.mock.env.MockEnvironment environment = new org.springframework.mock.env.MockEnvironment();
        environment.setActiveProfiles("test");
        interceptor = new WebSocketAuthInterceptor(jwtUtil, redisTemplate, tokenRevocationService, environment);
    }

    private ServletServerHttpRequest bearerRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer t.t.t");
        return new ServletServerHttpRequest(request);
    }

    private Claims claimsWithUser() {
        Claims claims = mock(Claims.class);
        when(claims.get("userId", Long.class)).thenReturn(7L);
        when(claims.getIssuedAt()).thenReturn(new Date());
        return claims;
    }

    @Test
    @DisplayName("未 kick 的有效 token：握手通过并写入 userId")
    void handshake_ok_whenNotKicked() {
        when(jwtUtil.getTokenDigest("t.t.t")).thenReturn("digest");
        when(redisTemplate.hasKey("blacklist:digest")).thenReturn(false);
        Claims claims = claimsWithUser();
        when(jwtUtil.parseToken("t.t.t")).thenReturn(claims);
        when(tokenRevocationService.isKicked(eq(7L), any(Date.class))).thenReturn(false);

        Map<String, Object> attributes = new java.util.HashMap<>();

        assertTrue(interceptor.beforeHandshake(bearerRequest(), null, mock(WebSocketHandler.class), attributes));
        assertEquals(7L, ((Number) attributes.get("userId")).longValue());
    }

    @Test
    @DisplayName("kick 之后的旧 token：握手拒绝")
    void handshake_rejected_whenKicked() {
        when(jwtUtil.getTokenDigest("t.t.t")).thenReturn("digest");
        when(redisTemplate.hasKey("blacklist:digest")).thenReturn(false);
        Claims claims = claimsWithUser();
        when(jwtUtil.parseToken("t.t.t")).thenReturn(claims);
        when(tokenRevocationService.isKicked(eq(7L), any(Date.class))).thenReturn(true);

        Map<String, Object> attributes = new java.util.HashMap<>();

        assertFalse(interceptor.beforeHandshake(bearerRequest(), null, mock(WebSocketHandler.class), attributes));
        assertFalse(attributes.containsKey("userId"));
    }
}
