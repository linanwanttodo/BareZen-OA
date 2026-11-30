package com.linan.office.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.linan.office.entity.OfficeMeetingBooking;

/**
 * 会议预订服务接口
 *
 * @author BareZen Team
 */
public interface IOfficeMeetingBookingService extends IService<OfficeMeetingBooking> {

    /**
     * 新增会议预订（事务内行锁 + 时间冲突校验，保证并发安全）
     *
     * <p>业务失败抛出 {@link com.linan.core.common.exception.BusinessException}，
     * 由全局异常处理器统一返回 Result，事务自动回滚。</p>
     *
     * @param booking 预订信息（roomId/startTime/endTime 已由 Controller 校验）
     */
    void saveBooking(OfficeMeetingBooking booking);

    /**
     * 编辑会议预订（复用新增路径的冲突校验与行锁机制，排除自身 id）
     *
     * <p>限制可更新字段白名单：title/startTime/endTime/attendees/remark；
     * 强制回填 roomUserId/bookerName 以请求时查询结果为准。</p>
     *
     * @param id 预订 ID
     * @param booking 待更新的字段（仅白名单字段生效）
     */
    void updateBooking(Long id, OfficeMeetingBooking booking);

    /**
     * 取消预订（管理员/持删除权限路径）。
     *
     * <p>软取消：保留预订记录并把状态置为已取消，写入取消人与取消时间，
     * 便于事后追溯；已取消的预订不再参与时段冲突判定。</p>
     *
     * @param id 预订 ID
     */
    void cancelBooking(Long id);

    /**
     * 取消预订（预订人本人路径）。
     *
     * <p>与 {@link #cancelBooking(Long)} 同一套软取消语义，但更新条件额外带上
     * bookerId，避免并发窗口内记录归属变化导致误取消他人预订。</p>
     *
     * @param id       预订 ID
     * @param bookerId 预订人用户ID（必须与库中记录一致）
     */
    void cancelBookingByBooker(Long id, Long bookerId);
}
