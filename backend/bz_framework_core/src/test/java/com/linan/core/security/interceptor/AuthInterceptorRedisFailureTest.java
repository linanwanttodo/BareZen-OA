package com.linan.core.security.interceptor;

import com.linan.core.security.JwtUtil;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * AuthInterceptor Redis 失败策略测试。
 *
 * <p>黑名单/kick 查询依赖 Redis：连接异常时 fail-closed 拒绝请求并返回 503
 * （宁可拒绝也不放行已吊销令牌），与凭据错误的 401 语义分开。</p>
 */
class AuthInterceptorRedisFailureTest {

    private static final String TEST_SECRET = "unit-test-secret-key-min-length-32-chars!!";

    private RedisTemplate<String, Object> redisTemplate;
    private ValueOperations<String, Object> valueOps;
    private AuthInterceptor interceptor;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redisTemplate = mock(RedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        interceptor = new AuthInterceptor(redisTemplate, new JwtUtil(TEST_SECRET, 86400000L), 86400000L);
    }

    private MockHttpServletRequest bearerRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/v1/users/page");
        request.addHeader("Authorization", "Bearer validtoken.sig.part");
        return request;
    }

    /** 非 Object 的 handler 会被 preHandle 提前放行，必须给一个真实 HandlerMethod */
    private HandlerMethod handlerMethod() throws NoSuchMethodException {
        return new HandlerMethod(new Object(), Object.class.getDeclaredMethod("hashCode"));
    }

    @Test
    @DisplayName("Redis 连接失败：fail-closed 返回 503，不放行")
    void redisDown_returns503() throws Exception {
        when(valueOps.get(anyString())).thenThrow(new RedisConnectionFailureException("down"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean allowed = interceptor.preHandle(bearerRequest(), response, handlerMethod());

        assertFalse(allowed);
        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, response.getStatus());
    }

    @Test
    @DisplayName("Redis 命令超时（Lettuce 停机时的真实异常形态）：同样 fail-closed 503")
    void redisCommandTimeout_returns503() throws Exception {
        when(valueOps.get(anyString()))
                .thenThrow(new org.springframework.dao.QueryTimeoutException("command timed out"));

        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean allowed = interceptor.preHandle(bearerRequest(), response, handlerMethod());

        assertFalse(allowed);
        assertEquals(HttpServletResponse.SC_SERVICE_UNAVAILABLE, response.getStatus());
    }

    @Test
    @DisplayName("Redis 正常且无黑名单：放行（对照用例）")
    void redisUp_noBlacklist_passes() throws Exception {
        when(valueOps.get(anyString())).thenReturn(null);
        Mockito.lenient().when(redisTemplate.hasKey(anyString())).thenReturn(false);
        // 有效 token 由 JwtUtil 签发
        JwtUtil jwtUtil = new JwtUtil(TEST_SECRET, 86400000L);
        String token = jwtUtil.createToken(7L, "tester");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/v1/users/page");
        request.addHeader("Authorization", "Bearer " + token);
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean allowed = interceptor.preHandle(request, response, handlerMethod());

        assertEquals(true, allowed);
        assertEquals(200, response.getStatus());
    }
}
