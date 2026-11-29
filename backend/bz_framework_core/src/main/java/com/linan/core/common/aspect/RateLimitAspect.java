package com.linan.core.common.aspect;

import com.linan.core.common.annotation.RateLimit;
import com.linan.core.common.api.Result;
import com.linan.core.common.util.IpUtil;
import com.linan.core.security.interceptor.AuthInterceptor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RateLimitAspect {

    private final StringRedisTemplate stringRedisTemplate;

    private final IpUtil ipUtil;

    private static final String RATE_LIMIT_PREFIX = "rate_limit:";

    /**
     * Redis 故障降级用的本地固定窗口计数：value = [windowStartSec, count]。
     * 单实例内存计数，多实例部署时各窗口独立（限流口径放宽而非拒绝服务）。
     */
    private final Map<String, long[]> localWindows = new ConcurrentHashMap<>();

    /** 本地窗口表上限：防 key 无界增长（超限直接放行，保可用性） */
    private static final int MAX_LOCAL_WINDOWS = 100_000;

    /** 降级 WARN 节流：两次告警最小间隔（毫秒） */
    private static final long DEGRADE_WARN_INTERVAL_MS = 30_000;

    private final AtomicLong lastDegradeWarnAt = new AtomicLong(0);

    /**
     * Lua 脚本：固定窗口计数器，每次调用都重新设置 TTL 防止 key 永久存在。
     *
     * KEYS[1] = 限流 key
     * ARGV[1] = 窗口内最大请求数
     * ARGV[2] = 窗口大小（秒）
     * 返回值：1=允许 0=拒绝
     */
    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT = new DefaultRedisScript<>(
            "local key = KEYS[1] " +
            "local limit = tonumber(ARGV[1]) " +
            "local window = tonumber(ARGV[2]) " +
            "local current = redis.call('INCR', key) " +
            "if current == 1 then " +
            "    redis.call('EXPIRE', key, window) " +
            "end " +
            "if current > limit then return 0 else return 1 end",
            Long.class
    );

    @Pointcut("@annotation(com.linan.core.common.annotation.RateLimit)")
    public void pointcut() {}

    @Around("pointcut()")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        RateLimit rateLimit = signature.getMethod().getAnnotation(RateLimit.class);

        String key = buildKey(rateLimit);
        String fullKey = RATE_LIMIT_PREFIX + key;

        Long result;
        try {
            result = stringRedisTemplate.execute(
                    RATE_LIMIT_SCRIPT,
                    List.of(fullKey),
                    String.valueOf(rateLimit.limit()),
                    String.valueOf(rateLimit.window())
            );
        } catch (Exception e) {
            // Redis 故障降级：本地窗口计数并记 WARN（节流），不把限流失败变成 500
            warnDegrade(e);
            if (!tryAcquireLocal(fullKey, rateLimit.limit(), rateLimit.window())) {
                return Result.error("请求过于频繁，请稍后再试");
            }
            return joinPoint.proceed();
        }
        if (result == null || result == 0) {
            return Result.error("请求过于频繁，请稍后再试");
        }

        return joinPoint.proceed();
    }

    /** 本地固定窗口计数：返回 true 表示放行 */
    private boolean tryAcquireLocal(String fullKey, int limit, int windowSeconds) {
        if (localWindows.size() > MAX_LOCAL_WINDOWS) {
            return true;
        }
        long nowSec = System.currentTimeMillis() / 1000;
        long[] slot = localWindows.compute(fullKey, (k, old) -> {
            if (old == null || nowSec - old[0] >= windowSeconds) {
                return new long[]{nowSec, 1};
            }
            old[1]++;
            return old;
        });
        return slot[1] <= limit;
    }

    private void warnDegrade(Exception e) {
        long now = System.currentTimeMillis();
        long last = lastDegradeWarnAt.get();
        if (now - last >= DEGRADE_WARN_INTERVAL_MS && lastDegradeWarnAt.compareAndSet(last, now)) {
            log.warn("Redis 不可用，限流降级为本地窗口计数（多实例口径放宽）: {}", e.getMessage());
        }
    }

    private String buildKey(RateLimit rateLimit) {
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return "unknown";
        }

        HttpServletRequest request = attributes.getRequest();
        String ip = ipUtil.getClientIp(request);

        if (rateLimit.key() != null && !rateLimit.key().isEmpty()) {
            // 固定 key 追加维度：已登录用户按用户维度、匿名请求按 IP 维度，
            // 避免「auth:login」这类全局窗口被单点耗尽导致误伤全员（或全员共享同一配额）
            Long userId = AuthInterceptor.getCurrentUserId();
            String dimension = userId != null ? "user:" + userId : "ip:" + ip;
            return rateLimit.key() + ":" + dimension;
        }

        String method = request.getMethod();
        String path = request.getRequestURI();
        return ip + ":" + method + ":" + path;
    }
}
