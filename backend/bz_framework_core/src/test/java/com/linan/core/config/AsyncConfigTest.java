package com.linan.core.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * AsyncConfig 线程池配置测试。
 *
 * <p>验证全项目只有一个业务异步池：{@code @Async} 经 {@code AsyncConfigurer} 选用
 * 与手动注入 {@code asyncTaskExecutor} 必须是同一实例，避免两套池子容量与
 * 拒绝策略各自为政。</p>
 */
class AsyncConfigTest {

    @Test
    @DisplayName("getAsyncExecutor 与 asyncTaskExecutor Bean 是同一实例")
    void getAsyncExecutor_returnsSingletonBean() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(AsyncConfig.class)) {
            AsyncConfig config = ctx.getBean(AsyncConfig.class);
            ThreadPoolTaskExecutor bean = ctx.getBean("asyncTaskExecutor", ThreadPoolTaskExecutor.class);

            assertSame(bean, config.getAsyncExecutor());
            assertSame(config.getAsyncExecutor(), config.getAsyncExecutor());
        }
    }

    @Test
    @DisplayName("容器中 TaskExecutor 类型 Bean 只有 asyncTaskExecutor 一个")
    void containerDefinesSingleTaskExecutor() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(AsyncConfig.class)) {
            var executors = ctx.getBeansOfType(TaskExecutor.class);

            assertEquals(1, executors.size());
            assertTrue(executors.containsKey("asyncTaskExecutor"));
        }
    }

    @Test
    @DisplayName("池参数：bz-async- 前缀、4/8/200、CallerRuns 拒绝策略")
    void poolParameters() {
        try (AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext(AsyncConfig.class)) {
            ThreadPoolTaskExecutor executor = ctx.getBean("asyncTaskExecutor", ThreadPoolTaskExecutor.class);
            ThreadPoolExecutor pool = executor.getThreadPoolExecutor();

            assertEquals("bz-async-", executor.getThreadNamePrefix());
            assertEquals(4, pool.getCorePoolSize());
            assertEquals(8, pool.getMaximumPoolSize());
            assertEquals(200, pool.getQueue().remainingCapacity());
            assertTrue(pool.getRejectedExecutionHandler() instanceof ThreadPoolExecutor.CallerRunsPolicy);
        }
    }
}
