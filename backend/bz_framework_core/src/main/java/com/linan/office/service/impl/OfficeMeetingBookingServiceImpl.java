package com.linan.office.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.linan.core.common.exception.BusinessException;
import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.office.entity.OfficeMeetingBooking;
import com.linan.office.entity.OfficeMeetingRoom;
import com.linan.office.mapper.OfficeMeetingBookingMapper;
import com.linan.office.mapper.OfficeMeetingRoomMapper;
import com.linan.office.service.IOfficeMeetingBookingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 会议预订服务实现
 *
 * @author BareZen Team
 */
@Service
public class OfficeMeetingBookingServiceImpl extends ServiceImpl<OfficeMeetingBookingMapper, OfficeMeetingBooking>
        implements IOfficeMeetingBookingService {

    private final OfficeMeetingRoomMapper roomMapper;

    /** 预订状态：0=已预订（占用时段） 1=已取消（让出时段，保留审计） */
    private static final String STATUS_BOOKED = "0";
    private static final String STATUS_CANCELLED = "1";

    /** 预订时间统一格式：数据库存 yyyy-MM-dd HH:mm，兼容前端带秒的输入 */
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm[:ss]");

    public OfficeMeetingBookingServiceImpl(OfficeMeetingRoomMapper roomMapper) {
        this.roomMapper = roomMapper;
    }

    /**
     * 新增会议预订（事务内行锁 + 时间冲突校验，保证并发安全）
     *
     * <p>业务失败抛出 {@link BusinessException}，由全局异常处理器统一返回 Result，
     * 事务自动回滚，避免「行锁已获取但保存失败」留下脏数据。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveBooking(OfficeMeetingBooking booking) {
        // 时间区间自校验：结束必须晚于开始，且不能预订已经结束的时段
        validateTimeRange(booking.getStartTime(), booking.getEndTime(), true);

        // 悲观锁：锁定会议室行，使同一会议室的并发预订串行化
        // （仅当锁查询结果为空时回退到普通查询，兼容无 FOR UPDATE 权限的只读场景）
        OfficeMeetingRoom room = roomMapper.selectByIdForUpdate(booking.getRoomId());
        if (room == null) {
            throw new BusinessException("会议室不存在");
        }
        booking.setRoomName(room.getRoomName());

        // 时间冲突校验：同一会议室时间区间重叠则拒绝
        long conflict = lambdaQuery()
                .eq(OfficeMeetingBooking::getRoomId, booking.getRoomId())
                .eq(OfficeMeetingBooking::getStatus, STATUS_BOOKED)
                .and(w -> w
                        .lt(OfficeMeetingBooking::getStartTime, booking.getEndTime())
                        .gt(OfficeMeetingBooking::getEndTime, booking.getStartTime()))
                .count();
        if (conflict > 0) {
            throw new BusinessException("该会议室在所选时间段已被预订");
        }

        // 预订人自动填充：后端兜底填真实用户名（JWT 中解析），禁止把 userId 当姓名落库
        Long userId = AuthInterceptor.getCurrentUserId();
        booking.setBookerId(userId);
        if (booking.getBookerName() == null || booking.getBookerName().isEmpty()) {
            booking.setBookerName(userId != null ? AuthInterceptor.getCurrentUsername() : null);
        }
        if (!save(booking)) {
            throw new BusinessException("预订失败");
        }
    }

    /**
     * 编辑会议预订（复用新增路径的冲突校验与行锁机制，排除自身 id）
     *
     * <p>限制可更新字段白名单：title/startTime/endTime/attendees/remark；
     * 强制回填 roomId/bookerName 以原始记录为准。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateBooking(Long id, OfficeMeetingBooking booking) {
        OfficeMeetingBooking existing = getById(id);
        if (existing == null) {
            throw new BusinessException("预订不存在");
        }
        if (STATUS_CANCELLED.equals(existing.getStatus())) {
            throw new BusinessException("该预订已取消，不能编辑");
        }

        // 悲观锁：锁定会议室行，使同一会议室的并发编辑串行化，
        // 防止两个编辑请求同时通过时间冲突校验后互相覆盖（与 saveBooking 同样的行锁机制）
        roomMapper.selectByIdForUpdate(existing.getRoomId());

        // 白名单字段拷贝：仅允许更新 title/startTime/endTime/attendees/remark
        existing.setTitle(booking.getTitle());
        existing.setStartTime(booking.getStartTime());
        existing.setEndTime(booking.getEndTime());
        existing.setAttendees(booking.getAttendees());
        existing.setRemark(booking.getRemark());

        // 时间区间自校验：编辑同样不能改成非法区间或已经结束的时段
        validateTimeRange(existing.getStartTime(), existing.getEndTime(), false);

        // 归属信息（roomId/roomName/bookerId/bookerName）不在白名单内，
        // 均保持 existing 从数据库读出的原值，防止通过编辑接口篡改归属

        // 时间冲突校验：排除自身 id
        long conflict = lambdaQuery()
                .eq(OfficeMeetingBooking::getRoomId, existing.getRoomId())
                .eq(OfficeMeetingBooking::getStatus, STATUS_BOOKED)
                .ne(OfficeMeetingBooking::getId, id)
                .and(w -> w
                        .lt(OfficeMeetingBooking::getStartTime, existing.getEndTime())
                        .gt(OfficeMeetingBooking::getEndTime, existing.getStartTime()))
                .count();
        if (conflict > 0) {
            throw new BusinessException("该会议室在所选时间段已被预订");
        }

        if (!updateById(existing)) {
            throw new BusinessException("编辑失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelBooking(Long id) {
        doCancel(id, null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelBookingByBooker(Long id, Long bookerId) {
        doCancel(id, bookerId);
    }

    /**
     * 软取消实现：条件更新 status 0 -> 1，写入取消人与取消时间。
     *
     * <p>用条件更新而不是先读后写，避免两个取消请求并发时后一个覆盖前一个的审计字段；
     * 0 行更新说明记录已被取消或已被删除，直接提示刷新。</p>
     *
     * @param bookerId 非空时追加归属条件（本人取消路径）
     */
    private void doCancel(Long id, Long bookerId) {
        LambdaUpdateWrapper<OfficeMeetingBooking> wrapper = new LambdaUpdateWrapper<OfficeMeetingBooking>()
                .eq(OfficeMeetingBooking::getId, id)
                .eq(OfficeMeetingBooking::getStatus, STATUS_BOOKED)
                .set(OfficeMeetingBooking::getStatus, STATUS_CANCELLED)
                .set(OfficeMeetingBooking::getCancelTime, LocalDateTime.now())
                .set(OfficeMeetingBooking::getCancelBy, AuthInterceptor.getCurrentUserId())
                .set(OfficeMeetingBooking::getCancelByName, AuthInterceptor.getCurrentUsername());
        if (bookerId != null) {
            wrapper.eq(OfficeMeetingBooking::getBookerId, bookerId);
        }
        if (!update(wrapper)) {
            throw new BusinessException("取消失败，预订可能已被取消或删除，请刷新后重试");
        }
    }

    /**
     * 校验会议时间区间
     *
     * <p>时间以字符串存储，冲突判定依赖字典序，因此格式必须统一；
     * 这里在写库前解析一次，格式非法或区间颠倒直接拒绝，避免脏数据进入冲突判定。</p>
     *
     * @param requireFutureStart 新增预订时要求开始时间不能早于当前时间（编辑历史记录不限制）
     */
    private void validateTimeRange(String startTime, String endTime, boolean requireFutureStart) {
        if (startTime == null || startTime.isBlank() || endTime == null || endTime.isBlank()) {
            throw new BusinessException("请选择会议开始与结束时间");
        }

        LocalDateTime start = parseTime(startTime, "开始时间");
        LocalDateTime end = parseTime(endTime, "结束时间");
        if (!start.isBefore(end)) {
            throw new BusinessException("会议结束时间必须晚于开始时间");
        }

        LocalDateTime now = LocalDateTime.now();
        if (!end.isAfter(now)) {
            throw new BusinessException("所选时间段已结束，请选择将来的时间");
        }
        if (requireFutureStart && start.isBefore(now)) {
            throw new BusinessException("会议开始时间不能早于当前时间");
        }
    }

    private LocalDateTime parseTime(String value, String fieldName) {
        try {
            return LocalDateTime.parse(value.trim(), TIME_FORMATTER);
        } catch (DateTimeParseException e) {
            throw new BusinessException(fieldName + "格式不正确，应为 yyyy-MM-dd HH:mm");
        }
    }
}
