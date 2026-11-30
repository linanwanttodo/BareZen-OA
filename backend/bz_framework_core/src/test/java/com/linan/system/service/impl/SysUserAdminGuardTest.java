package com.linan.system.service.impl;

import com.linan.core.common.exception.BusinessException;
import com.linan.core.security.TokenRevocationService;
import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.core.spi.permission.PermissionGateway;
import com.linan.system.entity.SysRole;
import com.linan.system.mapper.SysRoleMapper;
import com.linan.system.mapper.SysUserDeptMapper;
import com.linan.system.mapper.SysUserMapper;
import com.linan.system.mapper.SysUserRoleMapper;
import com.linan.system.service.ISysUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 用户管理保护规则单元测试。
 *
 * <p>验证三条规则：操作者不能移除自己的 admin 角色、系统必须保留至少一个
 * 启用状态的管理员（角色/删除/停用三处）、正常降权不受影响；以及管理端
 * 改密/重置/删除后旧令牌吊销。</p>
 */
class SysUserAdminGuardTest {

    private static final Long TARGET_ADMIN_ID = 99L;
    private static final Long OPERATOR_ID = 100L;
    private static final Long ADMIN_ROLE_ID = 1L;

    private SysUserMapper userMapper;
    private SysUserRoleMapper userRoleMapper;
    private SysRoleMapper roleMapper;
    private TokenRevocationService tokenRevocationService;
    private PermissionGateway permissionGateway;
    private ISysUserService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        userMapper = mock(SysUserMapper.class);
        userRoleMapper = mock(SysUserRoleMapper.class);
        roleMapper = mock(SysRoleMapper.class);
        tokenRevocationService = mock(TokenRevocationService.class);
        permissionGateway = mock(PermissionGateway.class);
        SysUserDeptMapper userDeptMapper = mock(SysUserDeptMapper.class);

        service = new SysUserServiceImpl(userRoleMapper, userDeptMapper, roleMapper,
                tokenRevocationService, permissionGateway);
        ReflectionTestUtils.setField(service, "baseMapper", userMapper);

        // 当前操作者（AuthInterceptor ThreadLocal）
        ThreadLocal<Long> holder = (ThreadLocal<Long>) ReflectionTestUtils.getField(AuthInterceptor.class,
                "currentUserIdHolder");
        holder.set(OPERATOR_ID);

        lenient().when(permissionGateway.isAdmin(TARGET_ADMIN_ID)).thenReturn(true);
        lenient().when(roleMapper.countActiveAdminUsers()).thenReturn(2L);
        lenient().when(userMapper.selectById(anyLong())).thenReturn(adminUser());
        lenient().when(roleMapper.selectBatchIds(anyList())).thenReturn(List.of(role(2L, "editor")));
    }

    @AfterEach
    void clearContext() {
        AuthInterceptor.clearCurrentUser();
    }

    private com.linan.system.entity.SysUser adminUser() {
        com.linan.system.entity.SysUser user = new com.linan.system.entity.SysUser();
        user.setId(TARGET_ADMIN_ID);
        user.setUserName("admin");
        return user;
    }

    private SysRole role(Long id, String roleKey) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setRoleKey(roleKey);
        return r;
    }

    @Test
    @DisplayName("assignRoles：操作者摘除自己的 admin 角色，拒绝")
    void assignRoles_selfDemotion_throws() {
        List<Long> nextRoleIds = List.of(2L, 3L);
        when(permissionGateway.isAdmin(OPERATOR_ID)).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.assignRoles(OPERATOR_ID, nextRoleIds));

        assertEquals("不能移除自己的管理员角色", ex.getMessage());
        verify(userRoleMapper, never()).deleteByUserId(anyLong());
    }

    @Test
    @DisplayName("assignRoles：摘除最后一个启用状态管理员的 admin 角色，拒绝")
    void assignRoles_lastAdmin_throws() {
        when(roleMapper.countActiveAdminUsers()).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.assignRoles(TARGET_ADMIN_ID, List.of(2L)));

        assertEquals("系统必须保留至少一个启用状态的管理员", ex.getMessage());
        verify(userRoleMapper, never()).deleteByUserId(anyLong());
    }

    @Test
    @DisplayName("assignRoles：存在其他启用状态管理员时正常降权成功")
    void assignRoles_demoteAdmin_ok() {
        when(roleMapper.countActiveAdminUsers()).thenReturn(2L);
        when(userRoleMapper.insertBatch(anyList())).thenReturn(1);

        service.assignRoles(TARGET_ADMIN_ID, List.of(2L));

        verify(userRoleMapper).deleteByUserId(TARGET_ADMIN_ID);
        verify(userRoleMapper).insertBatch(anyList());
    }

    @Test
    @DisplayName("deleteUserById：删除最后一个启用状态管理员，拒绝")
    void deleteUser_lastAdmin_throws() {
        when(roleMapper.countActiveAdminUsers()).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteUserById(TARGET_ADMIN_ID));

        assertEquals("系统必须保留至少一个启用状态的管理员，不能删除或停用该账号", ex.getMessage());
    }

    @Test
    @DisplayName("deleteUserById：不能删除当前登录账号")
    void deleteUser_selfDelete_throws() {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteUserById(OPERATOR_ID));

        assertEquals("不能删除当前登录账号", ex.getMessage());
    }

    @Test
    @DisplayName("changeUserStatus：停用最后一个启用状态管理员，拒绝")
    void changeStatus_disableLastAdmin_throws() {
        when(roleMapper.countActiveAdminUsers()).thenReturn(1L);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.changeUserStatus(TARGET_ADMIN_ID, "1"));

        assertEquals("系统必须保留至少一个启用状态的管理员，不能删除或停用该账号", ex.getMessage());
    }

    @Test
    @DisplayName("deleteUserById：非最后一个管理员，删除成功并吊销其全部令牌")
    void deleteUser_ok_kicksTokens() {
        doReturn(1).when(userMapper).deleteById(anyLong());

        service.deleteUserById(TARGET_ADMIN_ID);

        verify(userMapper).deleteById(TARGET_ADMIN_ID);
        verify(tokenRevocationService).kickAllTokensAfter(eq(TARGET_ADMIN_ID), anyLong());
    }

    @Test
    @DisplayName("updateUser：改密后吊销该用户全部令牌；未改密不吊销")
    void updateUser_passwordChange_kicks() {
        com.linan.system.entity.SysUser user = adminUser();
        user.setPassword("NewPass@2026");
        when(userMapper.updateById(any(com.linan.system.entity.SysUser.class))).thenReturn(1);

        service.updateUser(user);

        verify(tokenRevocationService).kickAllTokensAfter(eq(TARGET_ADMIN_ID), anyLong());

        com.linan.system.entity.SysUser noPassword = adminUser();
        when(userMapper.updateById(any(com.linan.system.entity.SysUser.class))).thenReturn(1);
        Mockito.clearInvocations(tokenRevocationService);
        service.updateUser(noPassword);
        verify(tokenRevocationService, never()).kickAllTokensAfter(anyLong(), anyLong());
    }

    @Test
    @DisplayName("updateUser：带状态字段停用最后一个管理员，拒绝（不能从编辑接口绕过）")
    void updateUser_disableLastAdmin_throws() {
        when(roleMapper.countActiveAdminUsers()).thenReturn(1L);
        com.linan.system.entity.SysUser user = adminUser();
        user.setStatus("1");

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateUser(user));

        assertEquals("系统必须保留至少一个启用状态的管理员，不能删除或停用该账号", ex.getMessage());
        verify(userMapper, never()).updateById(any(com.linan.system.entity.SysUser.class));
    }

    @Test
    @DisplayName("updateUser：停用他人后吊销其令牌")
    void updateUser_disableOther_kicks() {
        when(roleMapper.countActiveAdminUsers()).thenReturn(2L);
        when(userMapper.updateById(any(com.linan.system.entity.SysUser.class))).thenReturn(1);
        com.linan.system.entity.SysUser user = adminUser();
        user.setStatus("1");

        service.updateUser(user);

        verify(userMapper).updateById(any(com.linan.system.entity.SysUser.class));
        verify(tokenRevocationService).kickAllTokensAfter(eq(TARGET_ADMIN_ID), anyLong());
    }

    @Test
    @DisplayName("updateUser：状态值非法，拒绝")
    void updateUser_illegalStatus_throws() {
        com.linan.system.entity.SysUser user = adminUser();
        user.setStatus("9");

        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateUser(user));

        assertEquals("状态值不合法", ex.getMessage());
        verify(userMapper, never()).updateById(any(com.linan.system.entity.SysUser.class));
    }
}
