-- 开放平台 API Key 绑定所属用户：用户维度接口（如待办查询）只允许返回 Key 所属用户的数据，
-- 杜绝持有效 Key 者传任意 userId 查他人数据。NULL = 未绑定，不可调用用户维度接口。
ALTER TABLE `sys_api_key`
    ADD COLUMN `user_id` BIGINT NULL COMMENT '绑定的用户ID（NULL=未绑定，用户维度接口返回403）' AFTER `scopes`;
