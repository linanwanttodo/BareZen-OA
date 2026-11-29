package com.linan.core.mail;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 邮件专用线程池配置
 *
 * <p>邮件与业务异步池隔离：SMTP 卡死（虽有 10 秒超时兜底）或群发积压时，
 * 只丢弃新邮件而不占用 {@code asyncTaskExecutor} 的容量，避免公告群发
 * 拖慢审批通知等业务异步任务。</p>
 */
@Slf4j
@Configuration
public class MailExecutorConfig {

    /**
     * 邮件可丢（站内信是兜底渠道），队列满直接丢弃并记 WARN，不反压调用线程
     */
    @Bean(name = "mailTaskExecutor")
    public ThreadPoolTaskExecutor mailTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("bz-mail-");
        executor.setRejectedExecutionHandler((r, p) -> {
            log.warn("邮件发送队列已满，丢弃一封待发邮件（可由站内信兜底）");
        });
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }
}
