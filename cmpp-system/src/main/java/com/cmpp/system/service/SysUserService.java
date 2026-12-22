package com.cmpp.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.cmpp.common.result.PageResult;
import com.cmpp.system.entity.SysUser;

import java.util.List;
import java.util.Map;

/**
 * 用户服务
 * <p>开发者: licx 2026-12 全新重构</p>
 */
public interface SysUserService extends IService<SysUser> {

    /** 按登录账号查询未删除用户 */
    SysUser findByUsername(String username);

    /** 分页查询用户(关键字匹配账号/姓名/邮箱) */
    PageResult<SysUser> pageUsers(long pageNum, long pageSize, String keyword, Long nodeId);

    /** 新建用户并绑定角色; 密码为空时使用默认密码 */
    void createUser(SysUser user, List<Long> roleIds);

    /** 更新用户基本信息与角色(密码不在此修改) */
    void updateUser(SysUser user, List<Long> roleIds);

    /** 删除用户(逻辑删除)并清理角色关联 */
    void deleteUser(Long id);

    /** 重置密码(BCrypt) */
    void resetPassword(Long id, String rawPassword);

    /** 查询用户已绑定的角色 ID */
    List<Long> listRoleIds(Long userId);

    /** 全量覆盖分配用户角色 */
    void assignRoles(Long userId, List<Long> roleIds);

    /** 查询用户角色编码集合(供 Sa-Token) */
    List<String> listRoleCodes(Long userId);

    /** 查询用户权限标识集合(供 Sa-Token); admin 角色返回通配 * */
    List<String> listPermissions(Long userId);

    /**
     * 查询用户最宽数据范围(阶段9b-6b-2)。
     * admin 恒为 1(全部); 普通用户取其角色 data_scope 的最小值(1 全部 / 2 本节点 / 3 本人, 多角色取最宽);
     * 无角色时默认 1(开关默认关闭, 不影响历史行为)。
     */
    Integer maxDataScope(Long userId);

    /** 记录最近登录时间与 IP */
    void updateLoginInfo(Long userId, String ip);

    /**
     * 阶段9b-6b-2c 旧 cmpp_user 幂等导入。
     * <p>
     * 旧 16 位 MD5 哈希原样写入 password(登录时由 AuthServiceImpl 兼容校验并在成功后升级 BCrypt);
     * 不自动绑定功能角色(最小权限, 旧 cmpp_user_group 成员关系由 import_user_groups 按 username 补绑到 sys_user_group);
     * 旧用户无 node_id, nodeId 留空, 节点访问授权走 sys_user_node(9b-6b)。
     * </p>
     *
     * @param body 含 users 列表, 每项字段: oldId/id、username、cnName/cnname、password、email、
     *             phone/telphone、dept、sAMAccountName、state/status、banTime
     * @return userCreated/userUpdated/userSkipped/errors 统计
     */
    Map<String, Object> importLegacyUsers(Map<String, Object> body);
}
