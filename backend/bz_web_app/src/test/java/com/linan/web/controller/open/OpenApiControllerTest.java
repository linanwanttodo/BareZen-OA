package com.linan.web.controller.open;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.linan.core.common.annotation.RateLimit;
import com.linan.core.security.interceptor.OpenApiInterceptor;
import com.linan.hr.entity.AttLeaveRequest;
import com.linan.hr.service.IAttLeaveRequestService;
import com.linan.office.service.IOfficeSupplyService;
import com.linan.system.service.ISysNoticeService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * OpenApiController 单元测试
 *
 * <p>覆盖：查询范围锁定为 API Key 绑定用户（无法查他人数据）、未绑定 Key 返回错误、
 * 接口限流配置生效、响应不携带 reason 敏感字段。</p>
 */
@ExtendWith(MockitoExtension.class)
class OpenApiControllerTest {

    @Mock
    private IAttLeaveRequestService leaveService;

    @Mock
    private IOfficeSupplyService supplyService;

    @Mock
    private ISysNoticeService noticeService;

    private OpenApiController controller;

    @BeforeAll
    static void initTableInfoCache() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), AttLeaveRequest.class);
    }

    @BeforeEach
    void setUp() {
        controller = new OpenApiController(leaveService, supplyService, noticeService);
    }

    @Test
    @DisplayName("pendingLeaves 按绑定用户过滤、限流配置正确、响应不含 reason")
    void pendingLeaves_usesBoundUserId() throws Exception {
        Method method = OpenApiController.class.getMethod("pendingLeaves", Integer.class,
                jakarta.servlet.http.HttpServletRequest.class);

        // 限流配置：key/limit/window 与设计一致
        RateLimit rl = method.getAnnotation(RateLimit.class);
        assertNotNull(rl, "pendingLeaves 必须声明 @RateLimit");
        assertEquals("open:approval:leave", rl.key());
        assertEquals(30, rl.limit());
        assertEquals(60, rl.window());

        // 行为：查询条件强制带上绑定用户，响应不含 reason 敏感字段
        AttLeaveRequest r = new AttLeaveRequest();
        r.setId(1L);
        r.setUserId(7L);
        r.setUserName("张三");
        r.setReason("敏感事由，不应出现在开放接口响应中");
        Page<AttLeaveRequest> page = new Page<>(1, 20);
        page.setRecords(List.of(r));
        page.setTotal(1);
        when(leaveService.page(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(page);

        MockHttpServletRequest request = new MockHttpServletRequest(RequestMethod.GET.name(), "/api/open/v1/approvals/leave/pending");
        request.setAttribute(OpenApiInterceptor.ATTR_USER_ID, 7L);

        var result = controller.pendingLeaves(20, request);

        assertEquals(200, result.getCode());
        assertFalse(result.getData().stream().anyMatch(m -> m.containsKey("reason")),
                "开放接口响应不应携带 reason 敏感字段");
        assertEquals(1L, result.getData().get(0).get("id"));

        // 查询范围锁定绑定用户 7：渲染条件（MP 参数值惰性求值）后断言 user_id 条件存在且取值为 7
        ArgumentCaptor<LambdaQueryWrapper<AttLeaveRequest>> captor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(leaveService).page(any(Page.class), captor.capture());
        String sqlSegment = captor.getValue().getSqlSegment();
        assertTrue(sqlSegment.contains("user_id"), "查询条件必须含 user_id，实际: " + sqlSegment);
        assertTrue(captor.getValue().getParamNameValuePairs().containsValue(7L),
                "查询条件必须按绑定的 userId=7 过滤，实际参数: " + captor.getValue().getParamNameValuePairs());
    }

    @Test
    @DisplayName("pendingLeaves 未绑定用户的 Key 返回错误且不查库")
    void pendingLeaves_unboundKey_returnsError() {
        MockHttpServletRequest request = new MockHttpServletRequest(RequestMethod.GET.name(), "/api/open/v1/approvals/leave/pending");

        var result = controller.pendingLeaves(20, request);

        assertEquals(500, result.getCode());
        assertTrue(result.getMsg().contains("未绑定用户"));
        verify(leaveService, never()).page(any(Page.class), any(LambdaQueryWrapper.class));
    }

    @Test
    @DisplayName("pendingLeaves 无待审批数据返回空列表")
    void pendingLeaves_emptyList() {
        Page<AttLeaveRequest> page = new Page<>(1, 20);
        page.setRecords(List.of());
        page.setTotal(0);
        when(leaveService.page(any(Page.class), any(LambdaQueryWrapper.class))).thenReturn(page);

        MockHttpServletRequest request = new MockHttpServletRequest(RequestMethod.GET.name(), "/api/open/v1/approvals/leave/pending");
        request.setAttribute(OpenApiInterceptor.ATTR_USER_ID, 2L);

        var result = controller.pendingLeaves(20, request);

        assertEquals(200, result.getCode());
        assertNotNull(result.getData());
        assertTrue(result.getData().isEmpty());
    }
}
