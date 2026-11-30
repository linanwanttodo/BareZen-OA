package com.linan.office.service;

import com.linan.core.common.exception.BusinessException;
import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.office.entity.OfficeMeetingBooking;
import com.linan.office.entity.OfficeMeetingRoom;
import com.linan.web.BareZenApplication;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会议预订时间校验测试
 *
 * <p>时间以字符串存储，冲突判定依赖字典序，因此写库前必须保证格式统一、区间合法，
 * 否则非法数据会污染后续所有冲突判定。</p>
 */
@SpringBootTest(classes = BareZenApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Transactional
@DisplayName("会议预订时间校验")
class OfficeMeetingBookingServiceTest {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Autowired
    private IOfficeMeetingBookingService bookingService;

    @Autowired
    private IOfficeMeetingRoomService roomService;

    private OfficeMeetingRoom room;

    @BeforeEach
    void setUp() {
        room = new OfficeMeetingRoom();
        room.setRoomName("测试会议室-" + UUID.randomUUID().toString().substring(0, 6));
        room.setCapacity(10);
        room.setStatus("0");
        roomService.save(room);
    }

    @Test
    @DisplayName("新增：合法时间段预订成功，并回填会议室名称")
    void saveBooking_valid_success() {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));

        bookingService.saveBooking(booking);

        OfficeMeetingBooking saved = bookingService.getById(booking.getId());
        assertNotNull(saved);
        assertEquals(room.getRoomName(), saved.getRoomName());
    }

    @Test
    @DisplayName("新增：结束时间早于开始时间被拒绝")
    void saveBooking_endBeforeStart_rejected() {
        OfficeMeetingBooking booking = newBooking(future(1, 12), future(1, 10));

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(booking));
        assertTrue(ex.getMessage().contains("必须晚于开始时间"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("新增：开始与结束时间相同被拒绝")
    void saveBooking_sameStartAndEnd_rejected() {
        String same = future(1, 10);
        OfficeMeetingBooking booking = newBooking(same, same);

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(booking));
        assertTrue(ex.getMessage().contains("必须晚于开始时间"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("新增：已结束的时间段被拒绝")
    void saveBooking_pastPeriod_rejected() {
        OfficeMeetingBooking booking = newBooking(past(2, 9), past(2, 10));

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(booking));
        assertTrue(ex.getMessage().contains("已结束"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("新增：开始时间早于当前时间被拒绝")
    void saveBooking_startInPast_rejected() {
        OfficeMeetingBooking booking = newBooking(past(1, 5), future(1, 10));

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(booking));
        assertTrue(ex.getMessage().contains("不能早于当前时间"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("新增：时间格式不合法被拒绝")
    void saveBooking_invalidFormat_rejected() {
        OfficeMeetingBooking booking = newBooking("2026/01/01 10:00", "2026/01/01 11:00");

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(booking));
        assertTrue(ex.getMessage().contains("格式不正确"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("新增：时间为空被拒绝")
    void saveBooking_blankTime_rejected() {
        OfficeMeetingBooking booking = newBooking(null, future(1, 12));

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(booking));
        assertTrue(ex.getMessage().contains("请选择会议开始与结束时间"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("新增：带秒的时间格式被接受")
    void saveBooking_withSeconds_accepted() {
        OfficeMeetingBooking booking = newBooking(
                future(1, 10) + ":00", future(1, 11) + ":30");

        bookingService.saveBooking(booking);

        assertNotNull(bookingService.getById(booking.getId()));
    }

    @Test
    @DisplayName("新增：同一会议室时间重叠被拒绝")
    void saveBooking_overlap_rejected() {
        bookingService.saveBooking(newBooking(future(1, 10), future(1, 12)));

        OfficeMeetingBooking overlap = newBooking(future(1, 11), future(1, 13));

        BusinessException ex = assertThrows(BusinessException.class, () -> bookingService.saveBooking(overlap));
        assertTrue(ex.getMessage().contains("已被预订"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("编辑：改成已结束的时间段被拒绝")
    void updateBooking_pastPeriod_rejected() {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(booking);

        OfficeMeetingBooking change = newBooking(past(2, 9), past(2, 10));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.updateBooking(booking.getId(), change));
        assertTrue(ex.getMessage().contains("已结束"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("编辑：改成非法区间被拒绝")
    void updateBooking_endBeforeStart_rejected() {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(booking);

        OfficeMeetingBooking change = newBooking(future(2, 12), future(2, 10));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.updateBooking(booking.getId(), change));
        assertTrue(ex.getMessage().contains("必须晚于开始时间"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("编辑：合法的未来改动被接受")
    void updateBooking_valid_success() {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(booking);

        OfficeMeetingBooking change = newBooking(future(2, 14), future(2, 15));
        change.setTitle("改期后的会议");
        bookingService.updateBooking(booking.getId(), change);

        OfficeMeetingBooking after = bookingService.getById(booking.getId());
        assertEquals("改期后的会议", after.getTitle());
        assertEquals(future(2, 14), after.getStartTime());
    }

    @Test
    @DisplayName("取消：保留记录并写入取消人与取消时间")
    void cancelBooking_keepsRecordWithAudit() throws Exception {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(booking);

        setCurrentUser(7L, "张三");
        try {
            bookingService.cancelBooking(booking.getId());
        } finally {
            clearCurrentUser();
        }

        OfficeMeetingBooking after = bookingService.getById(booking.getId());
        assertNotNull(after, "取消后记录必须保留，便于审计追溯");
        assertEquals("1", after.getStatus());
        assertNotNull(after.getCancelTime());
        assertEquals(7L, after.getCancelBy());
        assertEquals("张三", after.getCancelByName());
    }

    @Test
    @DisplayName("取消：重复取消被原子条件拦截")
    void cancelBooking_twice_rejected() {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(booking);
        bookingService.cancelBooking(booking.getId());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.cancelBooking(booking.getId()));
        assertTrue(ex.getMessage().contains("取消失败"), "实际提示: " + ex.getMessage());
    }

    @Test
    @DisplayName("本人取消：非预订人无法取消他人预订")
    void cancelByBooker_wrongBooker_rejected() throws Exception {
        setCurrentUser(1L, "预订人");
        try {
            OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
            bookingService.saveBooking(booking);

            Long id = booking.getId();
            assertThrows(BusinessException.class, () -> bookingService.cancelBookingByBooker(id, 2L));
            assertEquals("0", bookingService.getById(id).getStatus());

            bookingService.cancelBookingByBooker(id, 1L);
            assertEquals("1", bookingService.getById(id).getStatus());
        } finally {
            clearCurrentUser();
        }
    }

    @Test
    @DisplayName("取消释放时间段：已取消的预订不再参与冲突判定")
    void cancelBooking_releasesTimeSlot() {
        OfficeMeetingBooking first = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(first);
        bookingService.cancelBooking(first.getId());

        OfficeMeetingBooking second = newBooking(future(1, 10), future(1, 12));
        second.setTitle("同一时间段重新预订");
        bookingService.saveBooking(second);

        assertEquals("同一时间段重新预订", bookingService.getById(second.getId()).getTitle());
    }

    @Test
    @DisplayName("编辑：已取消的预订不可再改")
    void updateBooking_cancelled_rejected() {
        OfficeMeetingBooking booking = newBooking(future(1, 10), future(1, 12));
        bookingService.saveBooking(booking);
        bookingService.cancelBooking(booking.getId());

        OfficeMeetingBooking change = newBooking(future(2, 14), future(2, 15));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> bookingService.updateBooking(booking.getId(), change));
        assertTrue(ex.getMessage().contains("已取消"), "实际提示: " + ex.getMessage());
    }

    private static void setCurrentUser(Long userId, String userName) throws Exception {
        setThreadLocal("currentUserIdHolder", userId);
        setThreadLocal("currentUsernameHolder", userName);
    }

    private static void clearCurrentUser() throws Exception {
        setThreadLocal("currentUserIdHolder", null);
        setThreadLocal("currentUsernameHolder", null);
    }

    private static void setThreadLocal(String fieldName, Object value) throws Exception {
        Field field = AuthInterceptor.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        ThreadLocal<Object> holder = (ThreadLocal<Object>) field.get(null);
        if (value == null) {
            holder.remove();
        } else {
            holder.set(value);
        }
    }

    private OfficeMeetingBooking newBooking(String start, String end) {
        OfficeMeetingBooking booking = new OfficeMeetingBooking();
        booking.setRoomId(room.getId());
        booking.setTitle("时间校验测试");
        booking.setStartTime(start);
        booking.setEndTime(end);
        return booking;
    }

    private String future(int plusDays, int hour) {
        return LocalDateTime.now().plusDays(plusDays).withHour(hour).withMinute(0).withSecond(0).withNano(0)
                .format(FMT);
    }

    private String past(int minusDays, int hour) {
        return LocalDateTime.now().minusDays(minusDays).withHour(hour).withMinute(0).withSecond(0).withNano(0)
                .format(FMT);
    }
}
