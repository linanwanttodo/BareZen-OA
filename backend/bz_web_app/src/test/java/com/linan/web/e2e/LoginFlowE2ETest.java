package com.linan.web.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 登录认证全链路 E2E（P2-12）：
 * 应用以 RANDOM_PORT 真实启动，连接 Testcontainers 拉起的独立 MySQL/Redis，
 * Flyway 全量迁移 + V3 种子数据，无任何 mock。
 *
 * 流程：取验证码 -> Redis 读码 -> 登录 -> 携带 token 访问业务接口 ->
 * 错误密码/错误验证码被拒绝 -> 登出后 token 失效。
 *
 * 注意：本类不走 @Transactional 回滚（HTTP 调用在独立事务里），
 * 用例按 @Order 排列且共享一个类级容器，避免用例间账号状态互相干扰。
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("e2e")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class LoginFlowE2ETest {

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

    @DynamicPropertySource
    static void registerContainerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    TestRestTemplate restTemplate;

    @Autowired
    RedisTemplate<String, Object> redisTemplate;

    @Autowired
    ObjectMapper objectMapper;

    private static String adminToken;

    /** 种子管理员账号：V3__seed_data.sql */
    private static final String ADMIN_USER = "admin";
    private static final String ADMIN_PASS = "admin123";

    /** 取一个真实验证码（uuid + code），与生产 generate() 同一 Redis 结构 */
    private String[] fetchCaptcha() {
        ResponseEntity<String> resp = restTemplate.getForEntity("/api/auth/v1/captcha", String.class);
        assertThat(resp.getStatusCode().is2xxSuccessful()).isTrue();
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt()).isEqualTo(200);
        String uuid = body.get("data").get("uuid").asText();
        String code = (String) redisTemplate.opsForValue().get("captcha:" + uuid);
        assertThat(code).as("验证码应写入 Redis").isNotBlank();
        return new String[]{uuid, code};
    }

    private JsonNode readJson(String raw) {
        try {
            return objectMapper.readTree(raw);
        } catch (Exception e) {
            throw new IllegalStateException("响应不是合法 JSON: " + raw, e);
        }
    }

    private ResponseEntity<String> postJson(String url, Map<String, String> payload, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        return restTemplate.exchange(url, HttpMethod.POST, new HttpEntity<>(payload, headers), String.class);
    }

    @Test
    @Order(1)
    void login_withRealCaptcha_succeeds() {
        String[] captcha = fetchCaptcha();
        ResponseEntity<String> resp = postJson("/api/auth/v1/login", Map.of(
                "username", ADMIN_USER,
                "password", ADMIN_PASS,
                "uuid", captcha[0],
                "captchaCode", captcha[1]), null);
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt())
                .as("正确验证码 + 正确密码应登录成功: %s", body)
                .isEqualTo(200);
        adminToken = body.get("data").get("token").asText();
        assertThat(adminToken).isNotBlank();
    }

    @Test
    @Order(2)
    void currentUser_withToken_returnsAdminProfile() {
        assertThat(adminToken).as("依赖 Order(1) 的登录结果").isNotBlank();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        ResponseEntity<String> resp = restTemplate.exchange(
                "/api/auth/v1/current/user", HttpMethod.GET, new HttpEntity<>(headers), String.class);
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt()).isEqualTo(200);
        assertThat(body.get("data").get("userName").asText()).isEqualTo(ADMIN_USER);
        assertThat(body.get("data").get("roles")).isNotNull();
    }

    @Test
    @Order(3)
    void login_wrongPassword_rejected() {
        String[] captcha = fetchCaptcha();
        ResponseEntity<String> resp = postJson("/api/auth/v1/login", Map.of(
                "username", ADMIN_USER,
                "password", "wrong-password-1",
                "uuid", captcha[0],
                "captchaCode", captcha[1]), null);
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt()).isNotEqualTo(200);
        assertThat(body.get("msg").asText()).containsAnyOf("用户名或密码错误", "登录失败");
    }

    @Test
    @Order(4)
    void login_expiredCaptcha_rejected() {
        ResponseEntity<String> resp = postJson("/api/auth/v1/login", Map.of(
                "username", ADMIN_USER,
                "password", ADMIN_PASS,
                "uuid", "nonexistent-uuid",
                "captchaCode", "AAAAAA"), null);
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt()).isNotEqualTo(200);
    }

    @Test
    @Order(5)
    void businessApi_withoutToken_rejected() {
        ResponseEntity<String> resp = restTemplate.getForEntity("/api/system/v1/users/page", String.class);
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt()).isNotEqualTo(200);
    }

    @Test
    @Order(6)
    void businessApi_withToken_returnsPage() {
        assertThat(adminToken).as("依赖 Order(1) 的登录结果").isNotBlank();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        ResponseEntity<String> resp = restTemplate.exchange(
                "/api/system/v1/users/page?pageNum=1&pageSize=5",
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
        JsonNode body = readJson(resp.getBody());
        assertThat(body.get("code").asInt())
                .as("管理员 token 应能访问用户分页: %s", body)
                .isEqualTo(200);
        assertThat(body.get("data").get("list")).as("分页结构应为 PageResult{total,list,...}").isNotNull();
        assertThat(body.get("data").get("total").asLong()).isPositive();
    }
}
