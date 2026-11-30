package com.linan.core.kb;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ViewCountBuffer 单元测试：内存路径的计数/换出/并发语义。
 * Redis 路径（去重、异常降级）由集成环境覆盖，这里用宽松 stub 隔离。
 */
class ViewCountBufferTest {

    private ViewCountBuffer newBuffer() {
        org.springframework.data.redis.core.StringRedisTemplate template =
                org.mockito.Mockito.mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        org.springframework.data.redis.core.ValueOperations<String, String> ops =
                org.mockito.Mockito.mock(org.springframework.data.redis.core.ValueOperations.class);
        org.mockito.Mockito.when(template.opsForValue()).thenReturn(ops);
        org.mockito.Mockito.when(ops.setIfAbsent(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any(TimeUnit.class))).thenReturn(true);
        return new ViewCountBuffer(template);
    }

    @Test
    @DisplayName("recordView：首次计入，同 key 第二次被 Redis 去重丢弃")
    void recordView_dedupByRedis() {
        org.springframework.data.redis.core.StringRedisTemplate template =
                org.mockito.Mockito.mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        org.springframework.data.redis.core.ValueOperations<String, String> ops =
                org.mockito.Mockito.mock(org.springframework.data.redis.core.ValueOperations.class);
        org.mockito.Mockito.when(template.opsForValue()).thenReturn(ops);
        org.mockito.Mockito.when(ops.setIfAbsent(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any(TimeUnit.class)))
                .thenReturn(true, false);
        ViewCountBuffer buffer = new ViewCountBuffer(template);

        assertTrue(buffer.recordView(1L, "u7"));
        assertFalse(buffer.recordView(1L, "u7"));
        Map<Long, Long> drained = buffer.drainAll();
        assertEquals(1, drained.get(1L));
    }

    @Test
    @DisplayName("recordView：Redis 降级时不去重，浏览功能不中断")
    void recordView_degradesWhenRedisDown() {
        org.springframework.data.redis.core.StringRedisTemplate template =
                org.mockito.Mockito.mock(org.springframework.data.redis.core.StringRedisTemplate.class);
        org.springframework.data.redis.core.ValueOperations<String, String> ops =
                org.mockito.Mockito.mock(org.springframework.data.redis.core.ValueOperations.class);
        org.mockito.Mockito.when(template.opsForValue()).thenReturn(ops);
        org.mockito.Mockito.when(ops.setIfAbsent(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any(TimeUnit.class)))
                .thenThrow(new org.springframework.data.redis.RedisConnectionFailureException("down"));
        ViewCountBuffer buffer = new ViewCountBuffer(template);

        assertTrue(buffer.recordView(2L, "u7"));
        assertTrue(buffer.recordView(2L, "u7"));
        assertEquals(2L, buffer.drainAll().get(2L));
    }

    @Test
    @DisplayName("drainAll：换出后清零，再次 drain 为空")
    void drainAll_swapsAndClears() {
        ViewCountBuffer buffer = newBuffer();
        buffer.recordView(3L, "u1");
        buffer.recordView(3L, "u2");
        buffer.recordView(4L, "u1");

        Map<Long, Long> first = buffer.drainAll();
        assertEquals(2L, first.get(3L));
        assertEquals(1L, first.get(4L));
        assertTrue(buffer.drainAll().isEmpty());
        assertTrue(buffer.isEmpty());
    }

    @Test
    @DisplayName("recordView：docId 为空直接拒绝")
    void recordView_nullDocRejected() {
        ViewCountBuffer buffer = newBuffer();
        assertFalse(buffer.recordView(null, "u7"));
        assertTrue(buffer.isEmpty());
    }

    @Test
    @DisplayName("并发 recordView：不丢计数")
    void recordView_concurrentNoLoss() throws Exception {
        ViewCountBuffer buffer = newBuffer();
        int threads = 8;
        int perThread = 500;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(threads);
        AtomicInteger accepted = new AtomicInteger();
        for (int t = 0; t < threads; t++) {
            final String viewer = "u" + t;
            pool.submit(() -> {
                try {
                    for (int i = 0; i < perThread; i++) {
                        if (buffer.recordView(9L, viewer)) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }
        assertTrue(latch.await(30, TimeUnit.SECONDS));
        pool.shutdown();
        assertEquals((long) accepted.get(), buffer.drainAll().get(9L));
    }

    @Test
    @DisplayName("tryBeginFlush：串行进入，endFlush 后可再次进入")
    void flushLock_serializes() {
        ViewCountBuffer buffer = newBuffer();
        assertTrue(buffer.tryBeginFlush());
        assertFalse(buffer.tryBeginFlush());
        buffer.endFlush();
        assertTrue(buffer.tryBeginFlush());
        buffer.endFlush();
    }
}
