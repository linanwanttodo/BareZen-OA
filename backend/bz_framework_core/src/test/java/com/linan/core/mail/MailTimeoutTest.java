package com.linan.core.mail;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.SimpleMailMessage;

import java.net.ServerSocket;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 邮件超时配置测试。
 *
 * <p>起一个只监听不响应的本地端口模拟「SMTP 服务器无响应」：连接建立后
 * JavaMail 等待 220 问候语，验证 {@code mail.smtp.timeout} 生效、
 * 发送在超时上限附近失败而不是永久阻塞。</p>
 */
class MailTimeoutTest {

    @Test
    @DisplayName("SMTP 无响应时按 timeout 失败返回，不永久阻塞")
    void sendMailTimesOutInsteadOfHanging() throws Exception {
        try (ServerSocket silentServer = new ServerSocket(0)) {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost("127.0.0.1");
            sender.setPort(silentServer.getLocalPort());
            sender.setUsername("test@example.com");
            // 不设密码时 JavaMail 在建连前就抛 AuthenticationFailedException，走不到 socket 超时
            sender.setPassword("dummy-password");
            Properties props = new Properties();
            props.put("mail.smtp.auth", "true");
            props.put("mail.smtp.connectiontimeout", "10000");
            props.put("mail.smtp.timeout", "10000");
            props.put("mail.smtp.writetimeout", "10000");
            sender.setJavaMailProperties(props);

            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom("test@example.com");
            message.setTo("to@example.com");
            message.setSubject("timeout-test");
            message.setText("body");

            long start = System.nanoTime();
            try {
                sender.send(message);
                throw new AssertionError("无响应 SMTP 不应发送成功");
            } catch (Exception expected) {
                long elapsedMillis = (System.nanoTime() - start) / 1_000_000;
                assertTrue(elapsedMillis >= 9000 && elapsedMillis <= 20000,
                        "应在 10 秒超时附近失败，实际耗时 " + elapsedMillis + "ms, 异常: "
                                + expected.getClass().getSimpleName() + ": " + expected.getMessage());
            }
        }
    }
}
