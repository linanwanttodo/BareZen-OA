package com.linan.system.service.impl;

import com.baomidou.mybatisplus.extension.service.IService;
import com.linan.system.service.ApprovalFlowEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 待审批业务单删除辅助
 *
 * <p>删除待审（status=0）单据时必须在同一事务内先取消审批引擎中
 * biz_type + biz_id 对应的待审节点，否则审批人待办列表里会留下
 * 点不进去的僵尸任务。各业务 Controller 的删除入口统一走本方法。</p>
 */
@Service
@RequiredArgsConstructor
public class ApprovalRequestDeleteService {

    private final ApprovalFlowEngineService flowEngine;

    /**
     * 事务内先取消该单据的全部待审节点，再删除业务记录
     *
     * @param service 业务单 Service（removeById 走逻辑删除）
     * @param bizType 审批引擎的业务类型标识（leave/overtime/travel/vehicle/supply）
     * @param id      业务单主键
     */
    @Transactional(rollbackFor = Exception.class)
    public <T> boolean deletePendingRequest(IService<T> service, String bizType, Long id) {
        flowEngine.revoke(bizType, id);
        return service.removeById(id);
    }
}
