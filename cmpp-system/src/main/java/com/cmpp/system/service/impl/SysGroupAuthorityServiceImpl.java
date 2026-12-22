package com.cmpp.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.SysGroupAuthority;
import com.cmpp.system.entity.SysUserGroup;
import com.cmpp.system.entity.SysUserGroupMember;
import com.cmpp.system.mapper.SysGroupAuthorityMapper;
import com.cmpp.system.mapper.SysUserGroupMapper;
import com.cmpp.system.mapper.SysUserGroupMemberMapper;
import com.cmpp.system.service.SysGroupAuthorityService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 用户组权限路径规则服务实现(保真旧 cmpp_authority + SecurityManager 判定语义)。
 * <p>开发者: licx 2026-12 全新重构</p>
 * <p>
 * 旧 SecurityManager 关键语义(见 cmpp_web security/SecurityManager.java):
 * 1) path 为空 -> 默认放行;
 * 2) 先取 type=0(排除) 规则, 任一 powerpath 正则 matches 且操作位命中 -> 拒绝;
 * 3) 再取 type=1(授权) 规则, 任一命中 -> 允许;
 * 4) 均未命中 -> 默认拒绝。
 * 注意旧代码用 {@link Pattern#matches} 全匹配, 且先把连续斜杠折叠为单个。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysGroupAuthorityServiceImpl
        extends ServiceImpl<SysGroupAuthorityMapper, SysGroupAuthority>
        implements SysGroupAuthorityService {

    /** 合法操作位: 1查看 2添加 4修改 8删除 16发布 */
    private static final int[] ACTION_BITS = {1, 2, 4, 8, 16};
    private static final String[] ACTION_LABELS = {"查看", "添加", "修改", "删除", "发布"};

    private final SysUserGroupMapper groupMapper;
    private final SysUserGroupMemberMapper memberMapper;

    @Override
    public PageResult<SysGroupAuthority> pageByGroup(Long groupId, long pageNum, long pageSize, String keyword) {
        Page<SysGroupAuthority> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<SysGroupAuthority> qw = new LambdaQueryWrapper<>();
        if (groupId != null) {
            qw.eq(SysGroupAuthority::getGroupId, groupId);
        }
        if (keyword != null && !keyword.isBlank()) {
            qw.and(w -> w.like(SysGroupAuthority::getPowerpath, keyword)
                    .or().like(SysGroupAuthority::getPermissionString, keyword));
        }
        qw.orderByDesc(SysGroupAuthority::getId);
        this.page(page, qw);
        return PageResult.of(page);
    }

    @Override
    public List<SysGroupAuthority> listByGroup(Long groupId) {
        if (groupId == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "用户组 ID 不能为空");
        }
        return this.list(new LambdaQueryWrapper<SysGroupAuthority>()
                .eq(SysGroupAuthority::getGroupId, groupId)
                .orderByDesc(SysGroupAuthority::getId));
    }

    @Override
    public void createAuthority(SysGroupAuthority a) {
        validateAndNormalize(a);
        if (a.getSource() == null || a.getSource().isBlank()) {
            a.setSource("manual");
        }
        this.save(a);
    }

    @Override
    public void updateAuthority(SysGroupAuthority a) {
        if (a.getId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "权限规则 ID 不能为空");
        }
        validateAndNormalize(a);
        this.updateById(a);
    }

    @Override
    public void deleteAuthority(Long id) {
        if (id == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "权限规则 ID 不能为空");
        }
        this.removeById(id);
    }

    /** 新增/更新共用校验: 组存在、类型合法、正则可编译、位掩码规范化并生成中文串 */
    private void validateAndNormalize(SysGroupAuthority a) {
        if (a.getGroupId() == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "所属用户组不能为空");
        }
        if (groupMapper.selectById(a.getGroupId()) == null) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "所属用户组不存在");
        }
        if (a.getAuthType() == null || (a.getAuthType() != 0 && a.getAuthType() != 1)) {
            a.setAuthType(1);
        }
        if (a.getPowerpath() == null || a.getPowerpath().isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "权限校验正则(powerpath)不能为空");
        }
        // 正则可编译性校验, 避免脏规则在求值时抛 PatternSyntaxException
        try {
            Pattern.compile(a.getPowerpath());
        } catch (PatternSyntaxException e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "权限正则非法: " + e.getDescription());
        }
        int bits = normalizeBits(a.getPermission());
        a.setPermission(bits);
        a.setPermissionString(permissionToString(bits));
    }

    /** 仅保留 1/2/4/8/16 合法位, 过滤非法位(如 32) */
    private int normalizeBits(Integer raw) {
        if (raw == null) {
            return 0;
        }
        int bits = 0;
        for (int b : ACTION_BITS) {
            if ((raw & b) != 0) {
                bits |= b;
            }
        }
        return bits;
    }

    /** 复刻旧 AuthorityAction.permissionToString: 按位拼接中文操作名 */
    private String permissionToString(int value) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ACTION_BITS.length; i++) {
            if ((value & ACTION_BITS[i]) > 0) {
                if (sb.length() > 0) {
                    sb.append(",");
                }
                sb.append(ACTION_LABELS[i]);
            }
        }
        return sb.toString();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLegacyAuthorities(Map<String, Object> body) {
        int created = 0, updated = 0, skipped = 0, groupMissing = 0;
        List<String> errors = new ArrayList<>();
        String batchId = body == null ? null : str(body.get("batchId"));
        if (batchId == null || batchId.isBlank()) {
            batchId = "auth-" + System.currentTimeMillis();
        }

        Object raw = body == null ? null : body.get("authorities");
        if (raw instanceof List<?> list) {
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) {
                    skipped++;
                    continue;
                }
                Integer legacyId = toInt(m.get("legacyId"));
                if (legacyId == null) {
                    legacyId = toInt(m.get("id"));
                }
                // 组映射: 优先新 groupId, 否则 legacyGroupId -> sys_user_group.old_id
                Long groupId = toLong(m.get("groupId"));
                Integer legacyGroupId = toInt(m.get("legacyGroupId"));
                if (groupId == null && legacyGroupId != null) {
                    SysUserGroup g = groupMapper.selectOne(new LambdaQueryWrapper<SysUserGroup>()
                            .eq(SysUserGroup::getOldId, legacyGroupId).last("limit 1"));
                    if (g != null) {
                        groupId = g.getId();
                    }
                }
                if (groupId == null) {
                    groupMissing++;
                    skipped++;
                    continue;
                }
                String powerpath = str(m.get("powerpath"));
                if (powerpath == null || powerpath.isBlank()) {
                    skipped++;
                    errors.add("规则缺少 powerpath: legacyId=" + legacyId);
                    continue;
                }
                int authType = toInt(m.get("authType")) == null ? 1 : toInt(m.get("authType"));
                // 兼容旧字段名 type
                if (m.get("authType") == null && m.get("type") != null) {
                    authType = toInt(m.get("type"));
                }
                int permission = toInt(m.get("permission")) == null ? 0 : toInt(m.get("permission"));
                String permissionString = str(m.get("permissionString"));
                if (permissionString == null || permissionString.isBlank()) {
                    permissionString = permissionToString(normalizeBits(permission));
                }

                // 幂等: 按 legacy_id(未删除) upsert
                SysGroupAuthority exist = legacyId == null ? null : this.getOne(new LambdaQueryWrapper<SysGroupAuthority>()
                        .eq(SysGroupAuthority::getLegacyId, legacyId).last("limit 1"));
                if (exist == null) {
                    SysGroupAuthority a = new SysGroupAuthority();
                    a.setGroupId(groupId);
                    a.setLegacyGroupId(legacyGroupId);
                    a.setLegacyId(legacyId);
                    a.setAuthType(authType == 0 ? 0 : 1);
                    a.setPermission(normalizeBits(permission));
                    a.setPermissionString(permissionString);
                    a.setPowerpath(powerpath);
                    a.setSource("legacy");
                    a.setBatchId(batchId);
                    this.save(a);
                    created++;
                } else {
                    exist.setGroupId(groupId);
                    exist.setLegacyGroupId(legacyGroupId);
                    exist.setAuthType(authType == 0 ? 0 : 1);
                    exist.setPermission(normalizeBits(permission));
                    exist.setPermissionString(permissionString);
                    exist.setPowerpath(powerpath);
                    exist.setSource("legacy");
                    exist.setBatchId(batchId);
                    this.updateById(exist);
                    updated++;
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batchId", batchId);
        result.put("authorityCreated", created);
        result.put("authorityUpdated", updated);
        result.put("authoritySkipped", skipped);
        result.put("groupMissing", groupMissing);
        result.put("errors", errors);
        return result;
    }

    @Override
    public Map<String, Object> evaluate(Map<String, Object> req) {
        String path = req == null ? null : str(req.get("path"));
        Integer action = resolveAction(req == null ? null : req.get("action"));
        List<Long> groupIds = new ArrayList<>();
        Object gids = req == null ? null : req.get("groupIds");
        if (gids instanceof List<?> list) {
            for (Object o : list) {
                Long gid = toLong(o);
                if (gid != null && !groupIds.contains(gid)) {
                    groupIds.add(gid);
                }
            }
        }
        Long userId = req == null ? null : toLong(req.get("userId"));
        if (userId != null) {
            List<SysUserGroupMember> members = memberMapper.selectList(new LambdaQueryWrapper<SysUserGroupMember>()
                    .eq(SysUserGroupMember::getUserId, userId));
            for (SysUserGroupMember m : members) {
                if (m.getGroupId() != null && !groupIds.contains(m.getGroupId())) {
                    groupIds.add(m.getGroupId());
                }
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("path", path);
        result.put("action", action);
        result.put("groupIds", groupIds);

        // 旧 SecurityManager: 空路径默认放行
        if (path == null || path.isBlank()) {
            result.put("allowed", true);
            result.put("decision", "empty_path_default_allow");
            result.put("matchedRules", List.of());
            return result;
        }
        if (action == null) {
            result.put("allowed", false);
            result.put("decision", "unknown_action");
            result.put("matchedRules", List.of());
            return result;
        }

        // 折叠连续斜杠(复刻旧 path.replaceAll("//+", "/"))
        String normalizedPath = path.replaceAll("//+", "/");
        List<SysGroupAuthority> rules = groupIds.isEmpty() ? List.of()
                : this.list(new LambdaQueryWrapper<SysGroupAuthority>()
                .in(SysGroupAuthority::getGroupId, groupIds));

        List<Map<String, Object>> denied = new ArrayList<>();
        List<Map<String, Object>> allowed = new ArrayList<>();
        // 1) 排除(authType=0) 优先
        for (SysGroupAuthority r : rules) {
            if (r.getAuthType() != null && r.getAuthType() == 0 && matches(r, normalizedPath, action)) {
                denied.add(toMatch(r));
            }
        }
        if (!denied.isEmpty()) {
            result.put("allowed", false);
            result.put("decision", "denied_by_exclude_rule");
            result.put("matchedRules", denied);
            return result;
        }
        // 2) 授权(authType=1)
        for (SysGroupAuthority r : rules) {
            if (r.getAuthType() != null && r.getAuthType() == 1 && matches(r, normalizedPath, action)) {
                allowed.add(toMatch(r));
            }
        }
        if (!allowed.isEmpty()) {
            result.put("allowed", true);
            result.put("decision", "allowed_by_grant_rule");
            result.put("matchedRules", allowed);
            return result;
        }
        // 3) 默认拒绝
        result.put("allowed", false);
        result.put("decision", "no_matching_grant_rule_default_deny");
        result.put("matchedRules", List.of());
        return result;
    }

    /** 复刻旧 checkPermission(List,path,pType): 正则 matches 全匹配且操作位命中 */
    private boolean matches(SysGroupAuthority r, String normalizedPath, int action) {
        if (r.getPowerpath() == null || r.getPermission() == null) {
            return false;
        }
        try {
            if (!Pattern.compile(r.getPowerpath()).matcher(normalizedPath).matches()) {
                return false;
            }
        } catch (PatternSyntaxException e) {
            log.warn("权限规则正则非法, 求值跳过: id={}, powerpath={}", r.getId(), r.getPowerpath());
            return false;
        }
        return (action & r.getPermission()) != 0;
    }

    private Map<String, Object> toMatch(SysGroupAuthority r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("legacyId", r.getLegacyId());
        m.put("groupId", r.getGroupId());
        m.put("authType", r.getAuthType());
        m.put("permission", r.getPermission());
        m.put("permissionString", r.getPermissionString());
        m.put("powerpath", r.getPowerpath());
        return m;
    }

    @Override
    public List<Map<String, Object>> actionMeta() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < ACTION_BITS.length; i++) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("value", ACTION_BITS[i]);
            m.put("label", ACTION_LABELS[i]);
            list.add(m);
        }
        return list;
    }

    /** action 兼容位整数(1/2/4/8/16)与字符串(view/add/edit/delete/publish) */
    private Integer resolveAction(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            int v = n.intValue();
            for (int b : ACTION_BITS) {
                if (b == v) {
                    return v;
                }
            }
            return normalizeBits(v);
        }
        String s = String.valueOf(o).trim().toLowerCase();
        return switch (s) {
            case "1", "view", "check", "read" -> 1;
            case "2", "add", "create" -> 2;
            case "4", "edit", "modify", "update" -> 4;
            case "8", "delete", "remove" -> 8;
            case "16", "publish" -> 16;
            default -> null;
        };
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
        Long l = toLong(o);
        return l == null ? null : l.intValue();
    }

    private String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
