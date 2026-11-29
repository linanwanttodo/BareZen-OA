package com.linan.web.websocket;

import com.linan.core.common.event.ApprovalCompletedEvent;
import com.linan.core.mail.MailService;
import com.linan.system.mapper.SysUserMapper;
import com.linan.system.service.ISysMessageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.Executor;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

/**
 * 审批事件事务边界测试。
 *
 * <p>验证监听器 {@code @TransactionalEventListener(AFTER_COMMIT)} 语义：
 * 事务回滚时不投递通知（否则用户看到「审批完成」但业务单未落库），
 * 事务提交后投递一次，非事务发布走 fallbackExecution 照常投递。</p>
 */
class ApprovalEventTransactionTest {

    private AnnotationConfigApplicationContext ctx;

    private void startContext() {
        ctx = new AnnotationConfigApplicationContext(TestConfig.class);
    }

    @AfterEach
    void closeContext() {
        if (ctx != null) {
            ctx.close();
        }
    }

    private TransactionTemplate newTxTemplate() {
        return new TransactionTemplate(ctx.getBean(PlatformTransactionManager.class));
    }

    @Test
    @DisplayName("事务回滚：监听器不投递")
    void rollbackDoesNotDeliver() {
        startContext();
        NotificationService ws = ctx.getBean(NotificationService.class);
        TransactionTemplate tx = newTxTemplate();

        tx.execute(status -> {
            ctx.publishEvent(new ApprovalCompletedEvent(1L, "t", "c"));
            status.setRollbackOnly();
            return null;
        });

        // 同步执行器下，若误用普通 @EventListener，此处已被调用
        verify(ws, never()).notifyUser(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("事务提交：监听器投递一次")
    void commitDeliversOnce() {
        startContext();
        NotificationService ws = ctx.getBean(NotificationService.class);
        TransactionTemplate tx = newTxTemplate();

        tx.execute(status -> {
            ctx.publishEvent(new ApprovalCompletedEvent(1L, "t", "c"));
            return null;
        });

        verify(ws, timeout(1000).times(1)).notifyUser(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("无事务发布（fallbackExecution）：照常投递一次")
    void nonTransactionalPublishStillDelivers() {
        startContext();
        NotificationService ws = ctx.getBean(NotificationService.class);

        ctx.publishEvent(new ApprovalCompletedEvent(1L, "t", "c"));

        verify(ws, timeout(1000).times(1)).notifyUser(anyLong(), anyString(), anyString());
    }

    @Configuration
    @EnableAsync
    @EnableTransactionManagement
    static class TestConfig {

        /** 同步执行器：AFTER_COMMIT 投递在提交线程内完成，断言无需轮询等待 */
        @Bean("taskExecutor")
        Executor taskExecutor() {
            return Runnable::run;
        }

        @Bean
        NotificationService notificationService() {
            return Mockito.mock(NotificationService.class);
        }

        @Bean
        ISysMessageService messageService() {
            return Mockito.mock(ISysMessageService.class);
        }

        @Bean
        MailService mailService() {
            return Mockito.mock(MailService.class);
        }

        @Bean
        SysUserMapper userMapper() {
            return Mockito.mock(SysUserMapper.class);
        }

        @Bean
        ApprovalNotificationEventListener listener(NotificationService ws, ISysMessageService ms,
                                                   MailService mail, SysUserMapper mapper) {
            return new ApprovalNotificationEventListener(ws, ms, mail, mapper);
        }

        /** 真实事务管理器（测试库仅做事务记账，不执行业务 SQL），保证 AFTER_COMMIT 同步语义真实生效 */
        @Bean
        PlatformTransactionManager txManager(
                @org.springframework.beans.factory.annotation.Value("${spring.datasource.url:jdbc:mysql://localhost:3306/barezen_test?useUnicode=true&characterEncoding=utf-8&sslMode=PREFERRED&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true}") String url,
                @org.springframework.beans.factory.annotation.Value("${spring.datasource.username:root}") String user,
                @org.springframework.beans.factory.annotation.Value("${spring.datasource.password:123456}") String password) {
            org.springframework.jdbc.datasource.DriverManagerDataSource ds =
                    new org.springframework.jdbc.datasource.DriverManagerDataSource(url, user, password);
            return new DataSourceTransactionManager(ds);
        }
    }
}
