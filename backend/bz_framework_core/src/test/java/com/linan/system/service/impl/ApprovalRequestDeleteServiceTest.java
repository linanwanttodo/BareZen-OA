package com.linan.system.service.impl;

import com.baomidou.mybatisplus.extension.service.IService;
import com.linan.system.service.ApprovalFlowEngineService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 待审批单删除辅助测试。
 *
 * <p>验证删除待审单据时先取消审批引擎中该单据的待审节点再删记录，
 * 同一事务内完成，审批人待办列表不留僵尸任务。</p>
 */
class ApprovalRequestDeleteServiceTest {

    @Test
    @DisplayName("deletePendingRequest：先 revoke 审批节点再删除记录")
    @SuppressWarnings("unchecked")
    void deletePendingRequest_revokesThenRemoves() {
        ApprovalFlowEngineService flowEngine = mock(ApprovalFlowEngineService.class);
        ApprovalRequestDeleteService service = new ApprovalRequestDeleteService(flowEngine);
        IService<Object> bizService = mock(IService.class);
        when(bizService.removeById(any(Long.class))).thenReturn(true);

        boolean ok = service.deletePendingRequest(bizService, "leave", 42L);

        assertTrue(ok);
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(flowEngine, bizService);
        inOrder.verify(flowEngine).revoke("leave", 42L);
        inOrder.verify(bizService).removeById(42L);
    }
}
