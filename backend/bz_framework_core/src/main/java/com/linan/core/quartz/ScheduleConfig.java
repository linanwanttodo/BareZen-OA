package com.linan.core.quartz;

import lombok.extern.slf4j.Slf4j;
import org.quartz.Scheduler;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/**
 * Quartz 调度配置
 *
 * 当 classpath 中存在 org.quartz.Scheduler 类时自动启用。
 * Spring Boot 的 spring-boot-starter-quartz 已提供自动配置，
 * 无需额外声明 SchedulerFactoryBean 等 Bean。
 *
 * 如需要自定义 Quartz 属性，可在 application.yml 中配置 spring.quartz.*。
 *
 * @author BareZen Team
 */
@Slf4j
@Configuration
@ConditionalOnClass(name = "org.quartz.Scheduler")
public class ScheduleConfig {

    /** 调度器（单实例形态为内存 JobStore，实例名带 NON_CLUSTERED 后缀） */
    private final Scheduler scheduler;

    public ScheduleConfig(@Autowired(required = false) Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    /**
     * 启动即打印调度模式，供运维核对当前部署形态：
     * 内存 JobStore（NON_CLUSTERED）= 单实例调度，多实例部署会重复执行定时任务。
     */
    @PostConstruct
    public void reportSchedulerMode() {
        if (scheduler == null) {
            log.warn("Quartz Scheduler 未装配，定时任务不可用");
            return;
        }
        try {
            String name = scheduler.getSchedulerName();
            boolean clustered = scheduler.getMetaData().isJobStoreClustered();
            log.info("调度模式: name={}, clustered={}. {}。当前为单实例部署形态：Quartz 内存 JobStore、"
                            + "WS 在线状态、调度锁均依赖单实例；多实例部署须先改造（JDBC JobStore + 单实例调度 + Redis 广播），"
                            + "见 README「单实例部署形态」章节。",
                    name, clustered,
                    clustered ? "JDBC JobStore 集群模式" : "内存 JobStore（NON_CLUSTERED），多实例会重复执行同一任务");
        } catch (Exception e) {
            log.warn("读取 Quartz 调度元数据失败: {}", e.getMessage());
        }
    }
}
