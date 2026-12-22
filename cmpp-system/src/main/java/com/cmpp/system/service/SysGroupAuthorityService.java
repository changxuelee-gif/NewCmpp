package com.cmpp.system.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.cmpp.common.result.PageResult;
import com.cmpp.system.entity.SysGroupAuthority;

import java.util.List;
import java.util.Map;

/**
 * 用户组权限路径规则服务(保真旧 cmpp_authority)。
 * <p>开发者: licx 2026-12 全新重构</p>
 * 旧语义: 组挂 powerpath 正则 + 位掩码; type=0 排除优先, type=1 授权;
 * 用户经 cmpp_user_group 多组聚合; 空路径默认放行, 其余默认拒绝。
 */
public interface SysGroupAuthorityService extends IService<SysGroupAuthority> {

    /** 按组分页查询规则(可按正则/权限描述关键字过滤) */
    PageResult<SysGroupAuthority> pageByGroup(Long groupId, long pageNum, long pageSize, String keyword);

    /** 按组列出全部规则(权限抽屉/求值用) */
    List<SysGroupAuthority> listByGroup(Long groupId);

    /** 新增规则(规范化位掩码并生成中文权限串, 校验正则) */
    void createAuthority(SysGroupAuthority authority);

    /** 更新规则 */
    void updateAuthority(SysGroupAuthority authority);

    /** 删除规则(逻辑删) */
    void deleteAuthority(Long id);

    /**
     * 旧 cmpp_authority 幂等导入。
     * body: {batchId?, authorities:[{legacyId, legacyGroupId, groupId, authType/type, permission,
     *        permissionString, powerpath, source}]}
     * 组映射: 优先 groupId(新雪花), 否则按 legacyGroupId -> sys_user_group.old_id; 缺失计入 groupMissing。
     */
    Map<String, Object> importLegacyAuthorities(Map<String, Object> body);

    /**
     * 复刻旧 SecurityManager.checkPermission 求值(供双跑比对/校验器)。
     * req: {userId?, groupIds?:[...], path, action(1/2/4/8/16 或 view/add/edit/delete/publish)}
     * 返回 {allowed, decision, action, path, matchedRules:[...]}。
     */
    Map<String, Object> evaluate(Map<String, Object> req);

    /** 操作位元数据(前端复选框) */
    List<Map<String, Object>> actionMeta();
}
