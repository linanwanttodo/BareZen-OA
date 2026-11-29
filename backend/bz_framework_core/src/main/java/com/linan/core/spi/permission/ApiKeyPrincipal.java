package com.linan.core.spi.permission;

/**
 * API Key 校验通过后的主体信息
 *
 * @param scopes 逗号分隔的权限范围
 * @param userId 绑定的用户ID（null=未绑定，用户维度接口应拒绝）
 */
public record ApiKeyPrincipal(String scopes, Long userId) {
}
