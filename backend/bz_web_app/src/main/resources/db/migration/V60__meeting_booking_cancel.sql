-- ============================================
-- BareZen_Base V60: 会议预订取消留痕
-- ============================================
-- 背景：原实现取消/删除预订走物理删除，会议室占用是释放了，但「谁在何时取消了
-- 哪场会议」没有任何痕迹，冲突排查与责任追溯都无从下手。
-- 方案：改为软取消，保留原始预订行 + 取消人 / 取消时间；冲突判定与列表只取
-- status='0' 的记录，已取消记录自动让出时段。
--
-- 约定：status '0'=已预订 '1'=已取消，与 office_meeting_room.status 语义一致。

ALTER TABLE `office_meeting_booking`
  ADD COLUMN `status` VARCHAR(1) NOT NULL DEFAULT '0' COMMENT '状态：0=已预订 1=已取消' AFTER `remark`,
  ADD COLUMN `cancel_time` DATETIME DEFAULT NULL COMMENT '取消时间' AFTER `status`,
  ADD COLUMN `cancel_by` BIGINT DEFAULT NULL COMMENT '取消人用户ID' AFTER `cancel_time`,
  ADD COLUMN `cancel_by_name` VARCHAR(50) DEFAULT NULL COMMENT '取消人姓名' AFTER `cancel_by`;

ALTER TABLE `office_meeting_booking`
  ADD KEY `idx_booking_status` (`status`),
  ADD KEY `idx_booking_booker_status` (`booker_id`, `status`);
