package com.linan.core.kb;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 浏览量缓冲
 *
 * <p>浏览量是高频低价值写入：每次详情 GET 都 UPDATE 同一行会在行锁上排队，
 * 且刷新页面即重复计数。这里改为两级缓冲：</p>
 * <ol>
 *   <li>Redis SETNX 按人按天去重（同一 viewer 对同一文档一天只计 1 次），
 *       TTL 24h 与自然日对齐，命中即丢弃不占内存</li>
 *   <li>去重通过的增量累加在内存 {@link AtomicLong}，由调度任务批量
 *       回写数据库（view_count = view_count + 增量）</li>
 * </ol>
 *
 * <p>降级路径：Redis 不可用时不去重（每人每次都计），浏览功能不中断；
 * 进程重启丢失未回写的内存增量可接受（浏览量非财务数据）。</p>
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ViewCountBuffer {

    private static final String SEEN_PREFIX = "kb:view:seen:";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final StringRedisTemplate stringRedisTemplate;
    private final AtomicBoolean flushing = new AtomicBoolean(false);
    private final ConcurrentHashMap<Long, AtomicLong> pending = new ConcurrentHashMap<>();

    /**
     * 记录一次浏览。返回 false 表示同一 viewer 当天已看过该文档，无需计数
     */
    public boolean recordView(Long docId, String viewerKey) {
        if (docId == null) {
            return false;
        }
        try {
            String key = SEEN_PREFIX + LocalDate.now().format(DAY) + ":" + docId + ":"
                    + (viewerKey == null ? "anon" : viewerKey);
            Boolean first = stringRedisTemplate.opsForValue()
                    .setIfAbsent(key, "1", TimeUnit.DAYS.toSeconds(1), TimeUnit.SECONDS);
            if (!Boolean.TRUE.equals(first)) {
                return false;
            }
        } catch (Exception e) {
            log.warn("浏览量去重查询失败，降级为不去重: {}", e.getMessage());
        }
        pending.computeIfAbsent(docId, k -> new AtomicLong()).incrementAndGet();
        return true;
    }

    /**
     * 取走全部待回写增量（换出后缓冲清零，供调度任务批量 UPDATE）
     */
    public Map<Long, Long> drainAll() {
        Map<Long, Long> out = new ConcurrentHashMap<>();
        for (Map.Entry<Long, AtomicLong> entry : pending.entrySet()) {
            long value = entry.getValue().getAndSet(0);
            if (value > 0) {
                out.put(entry.getKey(), value);
            }
        }
        return out;
    }

    /**
     * 调度回写入口：CAS 抢占，前一轮未结束时下一轮直接跳过。
     * 不用 ReentrantLock.tryLock：可重入锁在同线程会二次成功，跳过语义不成立
     */
    public boolean tryBeginFlush() {
        return flushing.compareAndSet(false, true);
    }

    public void endFlush() {
        flushing.set(false);
    }

    /**
     * 是否仍有未回写增量（条目常驻，看计数不看条目数）
     */
    public boolean isEmpty() {
        for (AtomicLong value : pending.values()) {
            if (value.get() > 0) {
                return false;
            }
        }
        return true;
    }
}
