package com.linan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.linan.core.common.exception.BusinessException;
import com.linan.core.security.PasswordUtil;
import com.linan.core.security.TokenRevocationService;
import com.linan.core.security.interceptor.AuthInterceptor;
import com.linan.core.spi.permission.PermissionGateway;
import com.linan.system.entity.SysRole;
import com.linan.system.entity.SysUser;
import com.linan.system.entity.SysUserDept;
import com.linan.system.entity.SysUserRole;
import com.linan.system.mapper.SysRoleMapper;
import com.linan.system.mapper.SysUserDeptMapper;
import com.linan.system.mapper.SysUserMapper;
import com.linan.system.mapper.SysUserRoleMapper;
import com.linan.system.service.ISysUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 系统用户 Service 实现
 *
 * 封装用户管理的核心业务逻辑，
 * Controller 层只需调用 Service 方法，不直接操作 Mapper。
 */
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements ISysUserService {

    private final SysUserRoleMapper userRoleMapper;

    private final SysUserDeptMapper userDeptMapper;

    private final SysRoleMapper roleMapper;

    private final TokenRevocationService tokenRevocationService;

    private final PermissionGateway permissionGateway;

    /** 超管角色键（与 PermissionGatewayImpl 保持一致） */
    private static final String ROLE_KEY_ADMIN = "admin";

    @Override
    public SysUser getUserByUserName(String userName) {
        if (userName == null || userName.trim().isEmpty()) {
            return null;
        }
        return baseMapper.selectOne(
                new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getUserName, userName.trim()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addUser(SysUser user) {
        if (user == null) {
            throw new BusinessException("用户信息不能为空");
        }
        if (user.getUserName() == null || user.getUserName().trim().isEmpty()) {
            throw new BusinessException("用户名不能为空");
        }
        Long count = baseMapper.selectCount(
                new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getUserName, user.getUserName().trim()));
        if (count > 0) {
            throw new BusinessException("用户名已存在");
        }

        // 密码加密前先做强密码策略校验
        if (user.getPassword() != null && !user.getPassword().isEmpty()) {
            String policyMsg = com.linan.core.security.PasswordUtil.validatePasswordPolicy(user.getPassword());
            if (policyMsg != null) {
                throw new BusinessException(policyMsg);
            }
            user.setPassword(PasswordUtil.encode(user.getPassword()));
        }

        // 状态默认值
        if (user.getStatus() == null) {
            user.setStatus("0");
        }

        int rows = baseMapper.insert(user);
        if (rows <= 0) {
            throw new BusinessException("新增用户失败");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchAddUsers(List<SysUser> users) {
        if (users == null || users.isEmpty()) {
            throw new BusinessException("请至少提供一条用户数据");
        }
        if (users.size() > 200) {
            throw new BusinessException("单次批量创建不能超过200条");
        }

        // 先整体校验、再统一写入：此前逐条 selectCount 查库（N+1）并用 subList 两两比对
        // 列表内重复（O(n²)）；改为一次 IN 查询 + 一个 Set 完成同等校验，语义与文案不变
        Set<String> names = new LinkedHashSet<>();
        for (SysUser user : users) {
            if (user == null) {
                throw new BusinessException("存在空用户数据，已回滚");
            }
            if (user.getUserName() == null || user.getUserName().trim().isEmpty()) {
                throw new BusinessException("存在用户名为空的记录，已回滚");
            }
            // 强密码策略校验（与注册/改密一致）
            String policyMsg = com.linan.core.security.PasswordUtil.validatePasswordPolicy(user.getPassword());
            if (policyMsg != null) {
                throw new BusinessException("用户 [" + user.getUserName() + "] " + policyMsg + "，已回滚");
            }
            if (!names.add(user.getUserName().trim())) {
                throw new BusinessException("列表中存在重复用户名 [" + user.getUserName() + "]，已回滚");
            }
        }

        List<SysUser> taken = baseMapper.selectList(
                new LambdaQueryWrapper<SysUser>()
                        .select(SysUser::getUserName)
                        .in(SysUser::getUserName, names));
        if (!taken.isEmpty()) {
            throw new BusinessException("用户名 [" + taken.get(0).getUserName() + "] 已存在，已回滚");
        }

        for (SysUser user : users) {
            if (user.getNickName() == null || user.getNickName().isBlank()) {
                user.setNickName(user.getUserName().trim());
            }
            if (user.getStatus() == null) {
                user.setStatus("0");
            }
            user.setPassword(PasswordUtil.encode(user.getPassword()));
        }
        boolean ok = saveBatch(users);
        if (!ok) {
            throw new BusinessException("批量新增用户失败，已回滚");
        }
        return users.size();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUser(SysUser user) {
        if (user == null || user.getId() == null) {
            throw new BusinessException("用户信息不完整");
        }

        // 如果传了密码，先做强密码策略校验再加密
        if (user.getPassword() != null && !user.getPassword().isEmpty()) {
            String policyMsg = com.linan.core.security.PasswordUtil.validatePasswordPolicy(user.getPassword());
            if (policyMsg != null) {
                throw new BusinessException(policyMsg);
            }
            user.setPassword(PasswordUtil.encode(user.getPassword()));
        } else {
            // 不更新密码字段
            user.setPassword(null);
        }

        // 编辑接口也不能绕过停用护栏：状态字段非空且为停用时，按 changeUserStatus 的规则校验
        boolean disabling = "1".equals(user.getStatus());
        if (user.getStatus() != null && !"0".equals(user.getStatus()) && !disabling) {
            throw new BusinessException("状态值不合法");
        }
        if (disabling) {
            Long operatorId = AuthInterceptor.getCurrentUserId();
            if (operatorId != null && operatorId.equals(user.getId())) {
                throw new BusinessException("不能停用当前登录账号");
            }
            guardAdminLoss(user.getId());
        }

        boolean ok = this.updateById(user);
        if (!ok) {
            throw new BusinessException("更新用户失败");
        }
        // 管理端改密或停用后旧令牌立即失效，不能沿用至自然过期
        if (user.getPassword() != null || disabling) {
            tokenRevocationService.kickAllTokensAfter(user.getId(), System.currentTimeMillis());
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, String oldPassword, String newPassword) {
        if (userId == null) {
            throw new BusinessException("用户ID不能为空");
        }
        if (oldPassword == null || oldPassword.trim().isEmpty()) {
            throw new BusinessException("旧密码不能为空");
        }
        if (newPassword == null || newPassword.trim().isEmpty()) {
            throw new BusinessException("新密码不能为空");
        }
        // 强密码策略：长度 >= 8 位，大小写字母+数字+特殊字符（与注册/改密接口一致）
        String policyMsg = com.linan.core.security.PasswordUtil.validatePasswordPolicy(newPassword);
        if (policyMsg != null) {
            throw new BusinessException(policyMsg);
        }

        SysUser user = baseMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        // 验证旧密码
        if (!PasswordUtil.matches(oldPassword, user.getPassword())) {
            throw new BusinessException("旧密码不正确");
        }

        // 更新新密码
        user.setPassword(PasswordUtil.encode(newPassword));
        baseMapper.updateById(user);
        tokenRevocationService.kickAllTokensAfter(userId, System.currentTimeMillis());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String resetPassword(Long id, String password) {
        if (password == null || password.isEmpty()) {
            return "新密码不能为空";
        }
        String policyMsg = PasswordUtil.validatePasswordPolicy(password);
        if (policyMsg != null) {
            return policyMsg;
        }
        SysUser user = baseMapper.selectById(id);
        if (user == null) {
            return "用户不存在";
        }
        user.setPassword(PasswordUtil.encode(password));
        boolean ok = updateById(user);
        if (ok) {
            tokenRevocationService.kickAllTokensAfter(id, System.currentTimeMillis());
        }
        return ok ? null : "重置失败";
    }

    @Override
    public List<Long> getUserRoleIds(Long userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        return userRoleMapper.selectByUserId(userId)
                .stream()
                .map(SysUserRole::getRoleId)
                .collect(Collectors.toList());
    }

    @Override
    public List<SysUserDept> getUserDepts(Long userId) {
        if (userId == null) {
            return Collections.emptyList();
        }
        return userDeptMapper.selectByUserId(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignRoles(Long userId, List<Long> roleIds) {
        if (userId == null) {
            throw new BusinessException("用户ID不能为空");
        }

        boolean targetIsAdmin = permissionGateway.isAdmin(userId);
        boolean nextListHasAdmin = roleIds != null && roleMapper.selectBatchIds(roleIds).stream()
                .anyMatch(r -> ROLE_KEY_ADMIN.equals(r.getRoleKey()));

        // 全量覆盖语义：新列表不含 admin 即摘除该角色。操作者不能摘除自己的 admin，
        // 否则一次误操作就把当前会话踢出管理能力
        Long operatorId = AuthInterceptor.getCurrentUserId();
        if (operatorId != null && operatorId.equals(userId) && targetIsAdmin && !nextListHasAdmin) {
            throw new BusinessException("不能移除自己的管理员角色");
        }
        // 系统必须保留至少一个启用状态的管理员，否则无人可管
        if (targetIsAdmin && !nextListHasAdmin && roleMapper.countActiveAdminUsers() <= 1) {
            throw new BusinessException("系统必须保留至少一个启用状态的管理员");
        }

        // 1. 删除原有角色关联
        userRoleMapper.deleteByUserId(userId);

        // 2. 批量插入新角色关联
        if (roleIds != null && !roleIds.isEmpty()) {
            List<SysUserRole> list = roleIds.stream().map(roleId -> {
                SysUserRole ur = new SysUserRole();
                ur.setUserId(userId);
                ur.setRoleId(roleId);
                return ur;
            }).collect(Collectors.toList());

            // 一次批量 insert，替代循环逐条插入
            int rows = userRoleMapper.insertBatch(list);
            if (rows <= 0) {
                throw new BusinessException("分配角色失败");
            }
        }
        // 注意：PermissionService 的权限集合缓存 60 秒，角色调整后旧权限最长还会生效 60 秒，属已知行为
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUserById(Long id) {
        if (id == null) {
            throw new BusinessException("用户ID不能为空");
        }
        Long operatorId = AuthInterceptor.getCurrentUserId();
        if (operatorId != null && operatorId.equals(id)) {
            throw new BusinessException("不能删除当前登录账号");
        }
        guardAdminLoss(id);
        boolean ok = removeById(id);
        if (!ok) {
            throw new BusinessException("删除失败");
        }
        tokenRevocationService.kickAllTokensAfter(id, System.currentTimeMillis());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUsers(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请至少提供一条用户数据");
        }
        Long operatorId = AuthInterceptor.getCurrentUserId();
        if (operatorId != null && ids.contains(operatorId)) {
            throw new BusinessException("不能删除当前登录账号");
        }
        for (Long id : ids) {
            guardAdminLoss(id);
        }
        boolean ok = removeByIds(ids);
        if (!ok) {
            throw new BusinessException("批量删除失败");
        }
        long now = System.currentTimeMillis();
        ids.forEach(id -> tokenRevocationService.kickAllTokensAfter(id, now));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changeUserStatus(Long id, String status) {
        if (id == null || (!"0".equals(status) && !"1".equals(status))) {
            throw new BusinessException("状态值不合法");
        }
        Long operatorId = AuthInterceptor.getCurrentUserId();
        if ("1".equals(status) && operatorId != null && operatorId.equals(id)) {
            throw new BusinessException("不能停用当前登录账号");
        }
        if ("1".equals(status)) {
            guardAdminLoss(id);
        }
        SysUser user = new SysUser();
        user.setId(id);
        user.setStatus(status);
        boolean ok = updateById(user);
        if (!ok) {
            throw new BusinessException("状态切换失败");
        }
        if ("1".equals(status)) {
            tokenRevocationService.kickAllTokensAfter(id, System.currentTimeMillis());
        }
    }

    /**
     * 保护规则：目标是管理员且系统只剩这一个启用状态的管理员时，拒绝删除/停用
     */
    private void guardAdminLoss(Long userId) {
        if (permissionGateway.isAdmin(userId) && roleMapper.countActiveAdminUsers() <= 1) {
            throw new BusinessException("系统必须保留至少一个启用状态的管理员，不能删除或停用该账号");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignDepts(Long userId, List<SysUserDept> deptList) {
        if (userId == null) {
            throw new BusinessException("用户ID不能为空");
        }

        // 1. 删除原有部门关联
        userDeptMapper.deleteByUserId(userId);

        // 2. 批量插入新关联
        if (deptList != null && !deptList.isEmpty()) {
            for (SysUserDept d : deptList) {
                d.setUserId(userId);
            }
            // 一次批量 insert，替代循环逐条插入
            int rows = userDeptMapper.insertBatch(deptList);
            if (rows <= 0) {
                throw new BusinessException("分配部门失败");
            }
        }
    }
}