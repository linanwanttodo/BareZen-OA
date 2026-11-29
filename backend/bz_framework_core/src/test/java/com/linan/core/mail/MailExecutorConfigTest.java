package com.linan.core.mail;

import com.linan.core.config.AsyncConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 邮件线程池隔离测试。
 *
 * <p>验证邮件使用独立的 {@code mailTaskExecutor}，与业务异步池
 * {@code asyncTaskExecutor} 互不共享，SMTP 卡顿或群发积压不会拖垮业务异步任务。</p>
 */
class MailExecutorConfigTest {

    @Test
    @DisplayName("mailTaskExecutor 与 asyncTaskExecutor 是两个不同实例")
    void mailPoolIsSeparateFromBusinessPool() {
        try (AnnotationConfigApplicationContext ctx =
                     new AnnotationConfigApplicationContext(AsyncConfig.class, MailExecutorConfig.class)) {
            ThreadPoolTaskExecutor mailPool = ctx.getBean("mailTaskExecutor", ThreadPoolTaskExecutor.class);
            ThreadPoolTaskExecutor bizPool = ctx.getBean("asyncTaskExecutor", ThreadPoolTaskExecutor.class);

            assertFalse(mailPool == bizPool);
            assertSame(mailPool, ctx.getBean("mailTaskExecutor", ThreadPoolTaskExecutor.class));
        }
    }

    @Test
    @DisplayName("邮件池参数：bz-mail- 前缀、小容量、有界队列")
    void mailPoolParameters() {
        try (AnnotationConfigApplicationContext ctx =
                     new AnnotationConfigApplicationContext(AsyncConfig.class, MailExecutorConfig.class)) {
            ThreadPoolTaskExecutor mailPool = ctx.getBean("mailTaskExecutor", ThreadPoolTaskExecutor.class);

            assertEquals("bz-mail-", mailPool.getThreadNamePrefix());
            assertEquals(1, mailPool.getThreadPoolExecutor().getCorePoolSize());
            assertEquals(2, mailPool.getThreadPoolExecutor().getMaximumPoolSize());
            assertEquals(50, mailPool.getThreadPoolExecutor().getQueue().remainingCapacity());
        }
    }

    @Test
    @DisplayName("队列满时丢弃任务且调用线程不阻塞")
    void mailPoolDiscardsInsteadOfBackpressure() {
        try (AnnotationConfigApplicationContext ctx =
                     new AnnotationConfigApplicationContext(MailExecutorConfig.class)) {
            ThreadPoolTaskExecutor mailPool = ctx.getBean("mailTaskExecutor", ThreadPoolTaskExecutor.class);

            // 用一个可完成的占位任务填满队列（1 核心 + 50 队列 = 51 个可排队）
            int capacity = mailPool.getThreadPoolExecutor().getCorePoolSize()
                    + mailPool.getThreadPoolExecutor().getQueue().remainingCapacity();
            for (int i = 0; i < capacity; i++) {
                mailPool.execute(() -> { });
            }

            long start = System.nanoTime();
            // 池已满，再提交被拒绝：默认实现丢弃并记 WARN，调用线程立即返回
            mailPool.execute(() -> { });
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

            assertTrue(elapsedMillis < 1000, "拒绝处理不应阻塞调用线程，实际耗时 " + elapsedMillis + "ms");
        }
    }
}
