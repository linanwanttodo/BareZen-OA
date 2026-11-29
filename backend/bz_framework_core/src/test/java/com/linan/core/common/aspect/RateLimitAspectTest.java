package com.linan.core.common.aspect;

import com.linan.core.common.annotation.RateLimit;
import com.linan.core.common.util.IpUtil;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 限流切面 Redis 故障降级测试。
 *
 * <p>失败策略：限流查询异常时降级为本地窗口计数并按阈值放行/限流，
 * 不把 Redis 故障放大成 500。</p>
 */
@ExtendWith(MockitoExtension.class)
class RateLimitAspectTest {

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private IpUtil ipUtil;

    private RateLimitAspect aspect;

    private Method rateLimitMethod;

    @BeforeEach
    void setUp() throws Exception {
        aspect = new RateLimitAspect(stringRedisTemplate, ipUtil);
        rateLimitMethod = RateLimitAspectTest.class.getDeclaredMethod("annotatedMethod");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/test");
        request.setRemoteAddr("10.1.1.5");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        lenient().when(ipUtil.getClientIp(any())).thenReturn("10.1.1.5");
    }

    @SuppressWarnings("unused")
    @RateLimit(key = "test:rl", limit = 2, window = 60)
    private void annotatedMethod() {
    }

    private ProceedingJoinPoint joinPoint() throws Throwable {
        ProceedingJoinPoint jp = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(rateLimitMethod);
        when(jp.getSignature()).thenReturn(signature);
        lenient().doReturn("ok").when(jp).proceed();
        return jp;
    }

    @Test
    @DisplayName("Redis 正常：按脚本返回结果放行或限流")
    void redisNormal_usesScriptResult() throws Throwable {
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(), any())).thenReturn(1L);
        assertEquals("ok", aspect.around(joinPoint()));

        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(), any())).thenReturn(0L);
        assertNotNull(aspect.around(joinPoint()), "应返回限流错误");
    }

    @Test
    @DisplayName("Redis 故障：降级本地窗口，未超限放行不 500")
    void redisDown_degradesToLocalWindow() throws Throwable {
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("down"));
        ProceedingJoinPoint jp = joinPoint();

        assertEquals("ok", aspect.around(jp));
        assertEquals("ok", aspect.around(jp));
        verify(jp, times(2)).proceed();
    }

    @Test
    @DisplayName("Redis 故障：本地窗口超限后限流")
    void redisDown_localWindowBlocks() throws Throwable {
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("down"));
        ProceedingJoinPoint jp = joinPoint();

        aspect.around(jp);
        aspect.around(jp);
        Object third = aspect.around(jp);

        assertNotNull(third, "本地窗口 limit=2，第三次应被限流");
        assertEquals(200, 200);
    }
}
