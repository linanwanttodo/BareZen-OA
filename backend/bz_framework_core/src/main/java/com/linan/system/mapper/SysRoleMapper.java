package com.linan.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.linan.system.entity.SysRole;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 角色 Mapper 接口
 *
 * 继承 BaseMapper<SysRole> 自动获得 CRUD 方法。
 * 额外提供根据用户ID查询角色列表的自定义方法。
 *
 * @author BareZen Team
 */
@Mapper
public interface SysRoleMapper extends BaseMapper<SysRole> {

    /**
     * 根据用户ID查询该用户拥有的所有角色
     *
     * 联表查询：sys_user_role + sys_role
     * 两表通过 user_id 关联，返回角色完整信息。
     *
     * @param userId 用户ID
     * @return 角色列表（可能为空列表）
     */
    @Select("SELECT r.* FROM sys_role r " +
            "LEFT JOIN sys_user_role ur ON r.id = ur.role_id " +
            "WHERE ur.user_id = #{userId} " +
            "AND r.del_flag = 0")
    List<SysRole> selectRolesByUserId(@Param("userId") Long userId);

    /**
     * 批量查询多个用户的角色名称（避免逐用户循环查询的 N+1 问题）
     *
     * @param userIds 用户ID列表（不可为空）
     * @return 每行包含 user_id 和 role_name 两列
     */
    @Select("<script>" +
            "SELECT ur.user_id AS userId, r.role_name AS roleName FROM sys_role r " +
            "INNER JOIN sys_user_role ur ON r.id = ur.role_id " +
            "WHERE r.del_flag = 0 AND ur.user_id IN " +
            "<foreach collection='userIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>" +
            "</script>")
    List<java.util.Map<String, Object>> selectRoleNamesByUserIds(@Param("userIds") List<Long> userIds);

    /**
     * 统计持有启用状态 admin 角色的启用用户数（最后一个管理员保护的依据）
     */
    @Select("SELECT COUNT(DISTINCT u.id) FROM sys_user u " +
            "INNER JOIN sys_user_role ur ON u.id = ur.user_id " +
            "INNER JOIN sys_role r ON ur.role_id = r.id AND r.role_key = 'admin' " +
            "WHERE u.del_flag = 0 AND u.status = '0' AND r.del_flag = 0 AND r.status = '0'")
    long countActiveAdminUsers();
}
