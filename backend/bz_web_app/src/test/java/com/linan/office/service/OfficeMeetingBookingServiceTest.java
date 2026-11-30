package com.linan.office.service;

import com.linan.core.common.exception.BusinessException;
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
