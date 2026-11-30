package com.linan.web.e2e;

import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Testcontainers 冒烟测试（P2-13）：
 * 验证本机 Docker 环境下能拉起 mysql:8.0 与 redis:7.0 容器并正常服务，
 * 这是 E2E 全栈测试的前置条件。disabledWithoutDocker 保证无 Docker 的
 * 环境自动跳过，不会拖垮常规 CI。
 */
@Testcontainers(disabledWithoutDocker = true)
class TestcontainersSmokeTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"))
            .withDatabaseName("barezen_e2e")
            .withUsername("e2e")
            .withPassword("e2e")
            .withStartupTimeout(Duration.ofMinutes(3));

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7.0"))
            .withExposedPorts(6379)
            .withStartupTimeout(Duration.ofMinutes(2));

    @Test
    void mysqlContainer_isReachable() {
        assertThat(MYSQL.isRunning()).isTrue();
        assertThat(MYSQL.getJdbcUrl()).contains("barezen_e2e");
        assertThat(MYSQL.getHost()).isNotBlank();
        assertThat(MYSQL.getMappedPort(3306)).isPositive();
    }

    @Test
    void redisContainer_isReachable() {
        assertThat(REDIS.isRunning()).isTrue();
        assertThat(REDIS.getMappedPort(6379)).isPositive();
    }
}
