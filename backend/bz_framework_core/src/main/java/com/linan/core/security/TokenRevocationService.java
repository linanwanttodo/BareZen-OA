package com.linan.core.security;

import com.linan.system.monitor.OnlineUserService;
import jakarta.servlet.http.Cookie;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.concurrent.TimeUnit;

/**
 * 令牌吊销服务
 *
 * <p>统一承载两类吊销能力，供登录登出（AuthServiceImpl）与管理端
 * 改密/重置/停用/删除（SysUserServiceImpl）共用，避免语义漂移：</p>
 * <ul>
 *   <li>{@link #revokeCurrentToken}：黑名单当前请求携带的令牌并在在线表强制下线（登出/刷新）</li>
 *   <li>{@link #kickAllTokensAfter}：写入 {@code token:kick:<userId>} 时间戳，
 *       AuthInterceptor 对比签发时间，使该用户所有更早签发的令牌在下次请求即失效（改密/停用）</li>
 * </ul>
 *
 * <p>TTL 固定 24 小时：与令牌最长生命周期一致，更早签发的令牌必然在此之前自然过期，
 * 吊销记录只需覆盖这一窗口。</p>
 */
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    private static final String BLACKLIST_PREFIX = "blacklist:";
    private static final String KICK_PREFIX = "token:kick:";
    private static final long REVOCATION_TTL_HOURS = 24;

    private final RedisTemplate<String, Object> redisTemplate;
    private final JwtUtil jwtUtil;
    private final OnlineUserService onlineUserService;

    /**
     * 吊销该用户在 issuedAtMillis 之前签发的全部令牌
     */
    public void kickAllTokensAfter(Long userId, long issuedAtMillis) {
        if (userId == null) {
            return;
        }
        redisTemplate.opsForValue().set(KICK_PREFIX + userId, issuedAtMillis, REVOCATION_TTL_HOURS, TimeUnit.HOURS);
    }

    /**
     * 判断令牌签发时间是否早于该用户的 kick 时间戳（改密/停用/强制下线后应为 true）。
     * REST 与 WebSocket 握手共用本判定，避免两处逻辑漂移
     */
    public boolean isKicked(Long userId, java.util.Date issuedAt) {
        if (userId == null) {
            return false;
        }
        Object kickedFrom = redisTemplate.opsForValue().get(KICK_PREFIX + userId);
        return kickedBy(kickedFrom, issuedAt);
    }

    /**
     * kick 时间戳与签发时间的纯比较逻辑（供 AuthInterceptor 等自行取 Redis 值的场景复用）
     */
    public static boolean kickedBy(Object kickedFrom, java.util.Date issuedAt) {
        return kickedFrom != null && issuedAt != null
                && issuedAt.getTime() < Long.parseLong(kickedFrom.toString());
    }

    /**
     * 吊销当前请求携带的令牌：优先 Authorization 头，其次 bz_token Cookie
     */
    public void revokeCurrentToken(String authHeader) {
        String token = null;
        if (StringUtils.hasText(authHeader) && authHeader.startsWith("Bearer ")) {
            token = authHeader.substring(7);
        } else {
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null && attributes.getRequest().getCookies() != null) {
                for (Cookie cookie : attributes.getRequest().getCookies()) {
                    if ("bz_token".equals(cookie.getName())) {
                        token = cookie.getValue();
                        break;
                    }
                }
            }
        }
        if (StringUtils.hasText(token)) {
            String digest = jwtUtil.getTokenDigest(token);
            redisTemplate.opsForValue().set(BLACKLIST_PREFIX + digest, "invalidated",
                    REVOCATION_TTL_HOURS, TimeUnit.HOURS);
            onlineUserService.forceLogout(token);
        }
    }
}
