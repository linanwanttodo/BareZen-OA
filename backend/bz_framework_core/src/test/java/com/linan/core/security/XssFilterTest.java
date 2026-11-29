package com.linan.core.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * XssFilter 行为契约：
 * 只净化含 HTML 标签的值，纯文本必须原样透传（不能把 & < > 转成实体）。
 */
class XssFilterTest {

    private final XssFilter filter = new XssFilter();

    @Test
    @DisplayName("纯文本参数原样透传：& < > 不被转义")
    void plainTextParameterPreserved() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/kb/v1/documents");
        request.addParameter("q", "a=1&b=2 且 5<6 且 x>3");
        AtomicReference<String> captured = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> captured.set(((jakarta.servlet.http.HttpServletRequest) req).getParameter("q")));

        assertEquals("a=1&b=2 且 5<6 且 x>3", captured.get());
    }

    @Test
    @DisplayName("含标签的参数被净化：script 被剥离")
    void tagPayloadSanitized() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/notice/v1");
        request.addParameter("content", "<script>alert(1)</script>正文");
        AtomicReference<String> captured = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> captured.set(((jakarta.servlet.http.HttpServletRequest) req).getParameter("content")));

        assertFalse(captured.get().contains("<script"), "script 标签应被剥离，实际: " + captured.get());
        assertTrue(captured.get().contains("正文"));
    }

    @Test
    @DisplayName("JSON 请求体：普通文本字段不被实体化，标签字段被净化")
    void jsonBodyMixedFields() throws Exception {
        String body = "{\"remark\":\"a=1&b=2\",\"content\":\"<img src=x onerror=alert(1)>hi\"}";
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/notice/v1");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        AtomicReference<String> captured = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            try (var in = req.getInputStream()) {
                captured.set(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        });

        assertTrue(captured.get().contains("a=1&b=2"), "普通文本不应被实体化，实际: " + captured.get());
        assertFalse(captured.get().contains("onerror"), "事件属性应被剥离，实际: " + captured.get());
    }

    @Test
    @DisplayName("Authorization 头原样透传，JWT 不被破坏")
    void authorizationHeaderUntouched() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/v1/current");
        request.addHeader("Authorization", "Bearer aaa.bbb.ccc");
        AtomicReference<String> captured = new AtomicReference<>();

        filter.doFilter(request, new MockHttpServletResponse(),
                (req, res) -> captured.set(((jakarta.servlet.http.HttpServletRequest) req).getHeader("Authorization")));

        assertEquals("Bearer aaa.bbb.ccc", captured.get());
    }
}
