package com.cmpp.system.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.SysMenu;
import com.cmpp.system.entity.SysRole;
import com.cmpp.system.entity.SysRoleMenu;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.entity.SysUserRole;
import com.cmpp.system.mapper.SysMenuMapper;
import com.cmpp.system.mapper.SysRoleMapper;
import com.cmpp.system.mapper.SysRoleMenuMapper;
import com.cmpp.system.mapper.SysUserMapper;
import com.cmpp.system.mapper.SysUserRoleMapper;
import com.cmpp.system.service.SysUserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 用户服务实现
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 负责用户 CRUD、BCrypt 密码、用户-角色关联, 以及向 Sa-Token 提供角色/权限集合。
 * 阶段9b-6b-2c: 新增旧 cmpp_user 幂等导入(旧 16 位 MD5 哈希原样保留, 登录时升级 BCrypt)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserServiceImpl extends ServiceImpl<SysUserMapper, SysUser> implements SysUserService {

    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysMenuMapper menuMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    public SysUser findByUsername(String username) {
        return this.getOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
    }

    @Override
    public PageResult<SysUser> pageUsers(long pageNum, long pageSize, String keyword, Long nodeId) {
        Page<SysUser> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysUser> qw = new LambdaQueryWrapper<>();
        if (StrUtil.isNotBlank(keyword)) {
            qw.and(w -> w.like(SysUser::getUsername, keyword)
                    .or().like(SysUser::getCnName, keyword)
                    .or().like(SysUser::getEmail, keyword));
        }
        if (nodeId != null) {
            qw.eq(SysUser::getNodeId, nodeId);
        }
        qw.orderByDesc(SysUser::getId);
        this.page(page, qw);
        return PageResult.of(page);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void createUser(SysUser user, List<Long> roleIds) {
        if (StrUtil.isBlank(user.getUsername())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "登录账号不能为空");
        }
        if (findByUsername(user.getUsername()) != null) {
            throw new BusinessException("登录账号已存在: " + user.getUsername());
        }
        // 新建用户未显式给密码时使用默认密码
        String rawPassword = StrUtil.isBlank(user.getPassword()) ? "Cmpp@2026" : user.getPassword();
        user.setPassword(passwordEncoder.encode(rawPassword));
        if (user.getStatus() == null) {
            user.setStatus(0);
        }
        if (user.getNodeId() == null) {
            user.setNodeId(CommonConstants.DEFAULT_NODE_ID);
        }
        this.save(user);
        saveUserRoles(user.getId(), roleIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUser(SysUser user, List<Long> roleIds) {
        if (user.getId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户 ID 不能为空");
        }
        // 更新接口不允许直接改密码, 密码走 resetPassword
        user.setPassword(null);
        this.updateById(user);
        if (roleIds != null) {
            userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>()
                    .eq(SysUserRole::getUserId, user.getId()));
            saveUserRoles(user.getId(), roleIds);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        this.removeById(id);
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, id));
    }

    @Override
    public void resetPassword(Long id, String rawPassword) {
        SysUser user = this.getById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.ERROR, "用户不存在");
        }
        if (StrUtil.isBlank(rawPassword) || rawPassword.length() < 6) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "新密码长度至少 6 位");
        }
        SysUser update = new SysUser();
        update.setId(id);
        update.setPassword(passwordEncoder.encode(rawPassword));
        this.updateById(update);
    }

    @Override
    public List<Long> listRoleIds(Long userId) {
        return userRoleMapper.selectList(new LambdaQueryWrapper<SysUserRole>()
                        .eq(SysUserRole::getUserId, userId))
                .stream().map(SysUserRole::getRoleId).toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignRoles(Long userId, List<Long> roleIds) {
        if (this.getById(userId) == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户不存在");
        }
        userRoleMapper.delete(new LambdaQueryWrapper<SysUserRole>()
                .eq(SysUserRole::getUserId, userId));
        saveUserRoles(userId, roleIds);
    }

    @Override
    public List<String> listRoleCodes(Long userId) {
        List<Long> roleIds = listRoleIds(userId);
        if (CollUtil.isEmpty(roleIds)) {
            return List.of();
        }
        return roleMapper.selectBatchIds(roleIds).stream()
                .map(SysRole::getRoleCode)
                .filter(StrUtil::isNotBlank)
                .toList();
    }

    @Override
    public List<String> listPermissions(Long userId) {
        List<String> roleCodes = listRoleCodes(userId);
        // 超级管理员拥有全部权限
        if (roleCodes.contains(CommonConstants.ROLE_ADMIN)) {
            return List.of("*");
        }
        List<Long> roleIds = listRoleIds(userId);
        if (CollUtil.isEmpty(roleIds)) {
            return List.of();
        }
        List<SysRoleMenu> roleMenus = roleMenuMapper.selectList(new LambdaQueryWrapper<SysRoleMenu>()
                .in(SysRoleMenu::getRoleId, roleIds));
        if (CollUtil.isEmpty(roleMenus)) {
            return List.of();
        }
        List<Long> menuIds = roleMenus.stream().map(SysRoleMenu::getMenuId).distinct().toList();
        return menuMapper.selectBatchIds(menuIds).stream()
                .map(SysMenu::getPerms)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();
    }

    @Override
    public Integer maxDataScope(Long userId) {
        // admin 恒为全部范围
        List<String> roleCodes = listRoleCodes(userId);
        if (roleCodes.contains(CommonConstants.ROLE_ADMIN)) {
            return 1;
        }
        List<Long> roleIds = listRoleIds(userId);
        if (CollUtil.isEmpty(roleIds)) {
            // 无角色: 灰度开关默认关闭, 这里给 1(不追加行级条件), 避免误锁死
            return 1;
        }
        // 多角色取最宽: data_scope 数值越小范围越大(1 全部 > 2 本节点 > 3 本人)
        return roleMapper.selectBatchIds(roleIds).stream()
                .map(SysRole::getDataScope)
                .filter(Objects::nonNull)
                .min(Integer::compareTo)
                .orElse(1);
    }

    @Override
    public void updateLoginInfo(Long userId, String ip) {
        SysUser update = new SysUser();
        update.setId(userId);
        update.setLastLoginTime(LocalDateTime.now());
        update.setLastLoginIp(ip);
        this.updateById(update);
    }

    /**
     * 阶段9b-6b-2c: 旧 cmpp_user 幂等导入。
     * <p>
     * 幂等键: 优先 legacy_id(旧自增主键), 未命中再按 username 兜底(兼容已存在的种子/手工账号)。
     * 密码策略: 旧 16 位 MD5 哈希原样写入(登录时 AuthServiceImpl 兼容并升级 BCrypt);
     * 重跑时若库中密码已升级为 BCrypt($2 开头), 保留不回退; 旧库 NULL/空密码给随机 BCrypt 占位(不可登录, 需重置)。
     * 权限策略: 不自动绑定功能角色(最小权限); 旧用户组关系由 import_user_groups 按 username 补绑。
     * 节点策略: 旧 cmpp_user 无 node_id, nodeId 留空, 登录兜底默认节点, 节点访问授权走 sys_user_node。
     * </p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLegacyUsers(Map<String, Object> body) {
        int created = 0, updated = 0, skipped = 0;
        List<String> errors = new ArrayList<>();
        Object usersRaw = body == null ? null : body.get("users");
        if (usersRaw instanceof List<?> users) {
            for (Object o : users) {
                if (!(o instanceof Map<?, ?> u)) {
                    continue;
                }
                try {
                    Long oldId = toLong(u.get("oldId"));
                    if (oldId == null) {
                        oldId = toLong(u.get("id"));
                    }
                    String username = str(u.get("username"));
                    if (username == null || username.isBlank()) {
                        skipped++;
                        errors.add("缺少 username: " + u);
                        continue;
                    }
                    username = username.trim();

                    // 1) 幂等查询: legacy_id 优先, username 兜底
                    SysUser exist = null;
                    if (oldId != null) {
                        exist = this.getOne(new LambdaQueryWrapper<SysUser>()
                                .eq(SysUser::getLegacyId, oldId).last("limit 1"));
                    }
                    if (exist == null) {
                        exist = findByUsername(username);
                    }

                    String cnName = firstNonBlank(str(u.get("cnName")), str(u.get("cnname")));
                    String email = str(u.get("email"));
                    String phone = firstNonBlank(str(u.get("phone")), str(u.get("telphone")));
                    Integer state = toInt(u.get("state"));
                    if (state == null) {
                        state = toInt(u.get("status"));
                    }
                    String legacyRemark = buildLegacyRemark(u, oldId);
                    String rawLegacyPwd = str(u.get("password"));

                    if (exist == null) {
                        // 2) 新建: 雪花 id 由 MyBatis-Plus ASSIGN_ID 生成, 不复用旧 int 主键
                        SysUser nu = new SysUser();
                        nu.setLegacyId(oldId);
                        nu.setUsername(username);
                        nu.setCnName(cnName);
                        nu.setEmail(email);
                        nu.setPhone(phone);
                        nu.setStatus(state != null ? state : 0);
                        nu.setNodeId(null);
                        // 旧哈希原样保留; 空/NULL 密码给随机 BCrypt 占位(保证 NOT NULL 且不可登录, 需管理员重置)
                        if (rawLegacyPwd != null && !rawLegacyPwd.isBlank()) {
                            nu.setPassword(rawLegacyPwd.trim());
                        } else {
                            nu.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
                        }
                        nu.setRemark(legacyRemark);
                        this.save(nu);
                        created++;
                    } else {
                        // 3) 更新: 仅补全非空字段; 密码已升级 BCrypt 则保留, 避免重跑把新哈希回退成旧哈希
                        boolean changed = false;
                        if (oldId != null && exist.getLegacyId() == null) {
                            exist.setLegacyId(oldId);
                            changed = true;
                        }
                        if (cnName != null && !cnName.equals(exist.getCnName())) {
                            exist.setCnName(cnName);
                            changed = true;
                        }
                        if (email != null && !email.equals(exist.getEmail())) {
                            exist.setEmail(email);
                            changed = true;
                        }
                        if (phone != null && !phone.equals(exist.getPhone())) {
                            exist.setPhone(phone);
                            changed = true;
                        }
                        if (state != null && !state.equals(exist.getStatus())) {
                            exist.setStatus(state);
                            changed = true;
                        }
                        if (rawLegacyPwd != null && !rawLegacyPwd.isBlank() && isLegacyPwd(exist.getPassword())) {
                            exist.setPassword(rawLegacyPwd.trim());
                            changed = true;
                        }
                        // 备注: 仅在原备注为空或尚未含迁移溯源时补入, 不覆盖人工备注
                        if (legacyRemark != null
                                && (StrUtil.isBlank(exist.getRemark()) || !exist.getRemark().contains("旧cmpp_user.id"))) {
                            exist.setRemark(legacyRemark);
                            changed = true;
                        }
                        if (changed) {
                            this.updateById(exist);
                        }
                        updated++;
                    }
                } catch (Exception e) {
                    skipped++;
                    errors.add("用户导入失败 " + u.get("username") + ": " + e.getMessage());
                    log.warn("[CMPP] 旧用户导入单条失败: {}", e.getMessage());
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userCreated", created);
        result.put("userUpdated", updated);
        result.put("userSkipped", skipped);
        result.put("errors", errors);
        log.info("[CMPP] 旧 cmpp_user 导入完成: created={}, updated={}, skipped={}", created, updated, skipped);
        return result;
    }

    /** 判断是否为旧 16 位 MD5 哈希形态(32 位大写 MD5 前 16 位, 十六进制) */
    private boolean isLegacyPwd(String pwd) {
        return pwd != null && pwd.matches("^[0-9A-Fa-f]{16}$");
    }

    /** 汇总旧库溯源信息到 remark(部门/sAMAccountName/停用时间/旧主键) */
    private String buildLegacyRemark(Map<?, ?> u, Long oldId) {
        List<String> parts = new ArrayList<>();
        String dept = str(u.get("dept"));
        if (dept != null && !dept.isBlank()) {
            parts.add("旧部门:" + dept.trim());
        }
        String sam = str(u.get("sAMAccountName"));
        if (sam != null && !sam.isBlank()) {
            parts.add("旧sAMAccountName:" + sam.trim());
        }
        String banTime = str(u.get("banTime"));
        if (banTime != null && !banTime.isBlank()) {
            parts.add("旧停用时间:" + banTime.trim());
        }
        if (oldId != null) {
            parts.add("旧cmpp_user.id:" + oldId);
        }
        return parts.isEmpty() ? null : String.join("; ", parts);
    }

    private String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return (b != null && !b.isBlank()) ? b : null;
    }

    private Long toLong(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer toInt(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    /** 保存用户-角色关联 */
    private void saveUserRoles(Long userId, List<Long> roleIds) {
        if (CollUtil.isEmpty(roleIds)) {
            return;
        }
        for (Long roleId : roleIds) {
            SysUserRole ur = new SysUserRole();
            ur.setUserId(userId);
            ur.setRoleId(roleId);
            userRoleMapper.insert(ur);
        }
    }
}
