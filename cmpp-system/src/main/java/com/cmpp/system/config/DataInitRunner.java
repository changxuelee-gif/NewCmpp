package com.cmpp.system.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.system.entity.*;
import com.cmpp.system.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 首次启动种子数据 + 菜单/角色绑定幂等同步
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 1) 仅当 sys_user 为空时: 写入默认节点、admin/editor 角色、内置管理员 admin/Admin@123;
 * 2) 每次启动都幂等同步菜单(目录 M/菜单 C/按钮 F)并确保 admin 绑定全部菜单,
 *    这样旧库升级到新阶段(如阶段4 新增操作日志/在线用户/菜单管理)后重启即可补齐, 无需手工 SQL。
 * admin 实际鉴权走通配 "*" (见 SysUserServiceImpl.listPermissions), 绑定菜单仅为前端角色权限树回显。
 * 生产环境建议首次登录后立即改密, 或通过环境变量 CMPP_ADMIN_PASSWORD 覆盖。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitRunner implements ApplicationRunner {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysMenuMapper menuMapper;
    private final SysNodeMapper nodeMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMenuMapper roleMenuMapper;
    private final SysUserGroupMapper userGroupMapper;
    private final PasswordEncoder passwordEncoder;

    /** 菜单种子项: key 为业务唯一键(有 perms 用 perms, 目录用 PATH:path); parentKey 引用父项 key */
    private record SeedMenu(String key, String parentKey, String name, String type, String path,
                             String component, String perms, String icon, int sortNo) {
    }

    /** 阶段4 全量菜单(与 Controller @SaCheckPermission 标识严格对齐) */
    private static final List<SeedMenu> SEEDS = List.of(
            new SeedMenu("dashboard:view", null, "工作台", "C", "/dashboard", "dashboard/index", "dashboard:view", "Odometer", 1),

            new SeedMenu("PATH:/system", null, "系统管理", "M", "/system", null, null, "Setting", 2),
            new SeedMenu("system:user:list", "PATH:/system", "用户管理", "C", "/system/user", "system/user/index", "system:user:list", "User", 1),
            new SeedMenu("system:user:add", "system:user:list", "用户新增", "F", null, null, "system:user:add", null, 1),
            new SeedMenu("system:user:edit", "system:user:list", "用户修改", "F", null, null, "system:user:edit", null, 2),
            new SeedMenu("system:user:remove", "system:user:list", "用户删除", "F", null, null, "system:user:remove", null, 3),
            new SeedMenu("system:user:reset", "system:user:list", "重置密码", "F", null, null, "system:user:reset", null, 4),
            new SeedMenu("system:role:list", "PATH:/system", "角色管理", "C", "/system/role", "system/role/index", "system:role:list", "UserFilled", 2),
            new SeedMenu("system:role:add", "system:role:list", "角色新增", "F", null, null, "system:role:add", null, 1),
            new SeedMenu("system:role:edit", "system:role:list", "角色修改", "F", null, null, "system:role:edit", null, 2),
            new SeedMenu("system:role:remove", "system:role:list", "角色删除", "F", null, null, "system:role:remove", null, 3),
            new SeedMenu("system:role:assign", "system:role:list", "角色授权", "F", null, null, "system:role:assign", null, 4),
            new SeedMenu("system:menu:list", "PATH:/system", "菜单管理", "C", "/system/menu", "system/menu/index", "system:menu:list", "Menu", 3),
            new SeedMenu("system:menu:add", "system:menu:list", "菜单新增", "F", null, null, "system:menu:add", null, 1),
            new SeedMenu("system:menu:edit", "system:menu:list", "菜单修改", "F", null, null, "system:menu:edit", null, 2),
            new SeedMenu("system:menu:remove", "system:menu:list", "菜单删除", "F", null, null, "system:menu:remove", null, 3),
            new SeedMenu("system:node:list", "PATH:/system", "节点环境", "C", "/system/node", "system/node/index", "system:node:list", "Connection", 4),
            new SeedMenu("system:node:add", "system:node:list", "节点新增", "F", null, null, "system:node:add", null, 1),
            new SeedMenu("system:node:edit", "system:node:list", "节点修改", "F", null, null, "system:node:edit", null, 2),
            new SeedMenu("system:node:remove", "system:node:list", "节点删除", "F", null, null, "system:node:remove", null, 3),
            new SeedMenu("system:operlog:list", "PATH:/system", "操作日志", "C", "/system/operlog", "system/operlog/index", "system:operlog:list", "Document", 5),
            new SeedMenu("system:operlog:remove", "system:operlog:list", "操作日志删除", "F", null, null, "system:operlog:remove", null, 1),
            new SeedMenu("system:loginlog:list", "PATH:/system", "登录日志", "C", "/system/loginlog", "system/loginlog/index", "system:loginlog:list", "Key", 6),
            new SeedMenu("system:loginlog:remove", "system:loginlog:list", "登录日志删除", "F", null, null, "system:loginlog:remove", null, 1),
            new SeedMenu("system:online:list", "PATH:/system", "在线用户", "C", "/system/online", "system/online/index", "system:online:list", "Monitor", 7),
            new SeedMenu("system:online:kick", "system:online:list", "强踢下线", "F", null, null, "system:online:kick", null, 1),
            // ===== 阶段9b-6b 用户组(对齐旧 cmpp_group/cmpp_user_group) =====
            new SeedMenu("system:group:list", "PATH:/system", "用户组管理", "C", "/system/user-group", "system/user-group/index", "system:group:list", "UserGroup", 8),
            new SeedMenu("system:group:add", "system:group:list", "用户组新增", "F", null, null, "system:group:add", null, 1),
            new SeedMenu("system:group:edit", "system:group:list", "用户组修改/成员分配", "F", null, null, "system:group:edit", null, 2),
            new SeedMenu("system:group:remove", "system:group:list", "用户组删除", "F", null, null, "system:group:remove", null, 3),

            new SeedMenu("PATH:/form", null, "表单引擎", "M", "/form", null, null, "Tickets", 3),
            new SeedMenu("form:def:list", "PATH:/form", "表单定义", "C", "/form", "form/index", "form:def:list", "Tickets", 1),
            new SeedMenu("form:def:add", "form:def:list", "表单新增", "F", null, null, "form:def:add", null, 1),
            new SeedMenu("form:def:edit", "form:def:list", "表单修改", "F", null, null, "form:def:edit", null, 2),
            new SeedMenu("form:def:remove", "form:def:list", "表单删除", "F", null, null, "form:def:remove", null, 3),
            new SeedMenu("form:def:publish", "form:def:list", "表单发布", "F", null, null, "form:def:publish", null, 4),

            new SeedMenu("PATH:/content", null, "内容管理", "M", "/content", null, null, "Files", 4),
            new SeedMenu("content:list", "PATH:/content", "内容列表", "C", "/content", "content/index", "content:list", "DocumentCopy", 1),
            new SeedMenu("content:add", "content:list", "内容新增", "F", null, null, "content:add", null, 1),
            new SeedMenu("content:edit", "content:list", "内容修改", "F", null, null, "content:edit", null, 2),
            new SeedMenu("content:remove", "content:list", "内容删除", "F", null, null, "content:remove", null, 3),
            new SeedMenu("content:publish", "content:list", "内容发布", "F", null, null, "content:publish", null, 4),

            new SeedMenu("resource:file:list", null, "资源库", "C", "/resource", "resource/index", "resource:file:list", "FolderOpened", 5),
            new SeedMenu("resource:file:upload", "resource:file:list", "文件上传", "F", null, null, "resource:file:upload", null, 1),
            new SeedMenu("resource:file:remove", "resource:file:list", "文件删除", "F", null, null, "resource:file:remove", null, 2),
            new SeedMenu("resource:file:edit", "resource:file:list", "文件编辑/移动", "F", null, null, "resource:file:edit", null, 3),
            new SeedMenu("resource:file:import", "resource:file:list", "旧资源导入", "F", null, null, "resource:file:import", null, 4),
            new SeedMenu("resource:folder:add", "resource:file:list", "文件夹新增", "F", null, null, "resource:folder:add", null, 5),
            new SeedMenu("resource:folder:edit", "resource:file:list", "文件夹重命名/移动", "F", null, null, "resource:folder:edit", null, 6),
            new SeedMenu("resource:folder:remove", "resource:file:list", "文件夹删除", "F", null, null, "resource:folder:remove", null, 7),
            // ===== 阶段8 动态发布(模板管理/页面管理/发布监控) =====
            new SeedMenu("PATH:/publish", null, "动态发布", "M", "/publish", null, null, "Promotion", 6),
            new SeedMenu("publish:page:list", "PATH:/publish", "模板管理", "C", "/publish/template", "publish/template", "publish:page:list", "Document", 1),
            new SeedMenu("publish:page:add", "publish:page:list", "模板新增", "F", null, null, "publish:page:add", null, 1),
            new SeedMenu("publish:page:edit", "publish:page:list", "模板修改", "F", null, null, "publish:page:edit", null, 2),
            new SeedMenu("publish:page:remove", "publish:page:list", "模板删除", "F", null, null, "publish:page:remove", null, 3),
            new SeedMenu("publish:page:manage", "PATH:/publish", "页面管理", "C", "/publish/page", "publish/page", "publish:page:manage", "Files", 2),
            new SeedMenu("publish:page:publish", "publish:page:manage", "发布/下线", "F", null, null, "publish:page:publish", null, 1),
            new SeedMenu("publish:page:cache", "publish:page:manage", "缓存失效", "F", null, null, "publish:page:cache", null, 2),
            new SeedMenu("publish:monitor:view", "PATH:/publish", "发布监控", "C", "/publish/monitor", "publish/monitor", "publish:monitor:view", "DataLine", 3),

            new SeedMenu("PATH:/workflow", null, "审核工作流", "M", "/workflow", null, null, "Share", 7),
            new SeedMenu("workflow:def:list", "PATH:/workflow", "流程定义", "C", "/workflow/definition", "workflow/definition", "workflow:def:list", "Share", 1),
            new SeedMenu("workflow:def:deploy", "workflow:def:list", "流程部署", "F", null, null, "workflow:def:deploy", null, 1),
            new SeedMenu("workflow:def:rollback", "workflow:def:list", "版本回滚", "F", null, null, "workflow:def:rollback", null, 2),
            new SeedMenu("workflow:def:bind", "workflow:def:list", "绑定表单", "F", null, null, "workflow:def:bind", null, 3),
            new SeedMenu("workflow:instance:list", "PATH:/workflow", "流程实例", "C", "/workflow/instance", "workflow/instance", "workflow:instance:list", "List", 2),
            new SeedMenu("workflow:instance:terminate", "workflow:instance:list", "终止实例", "F", null, null, "workflow:instance:terminate", null, 1),
            new SeedMenu("workflow:task:todo", "PATH:/workflow", "待办审批", "C", "/workflow/todo", "workflow/todo", "workflow:task:todo", "Bell", 3),
            new SeedMenu("workflow:def:enable", "workflow:def:list", "停用/启用流程", "F", null, null, "workflow:def:enable", null, 4),
            new SeedMenu("workflow:legacy:list", "PATH:/workflow", "旧流程归档", "C", "/workflow/legacy", "workflow/legacy", "workflow:legacy:list", "Archive", 4),
            new SeedMenu("workflow:legacy:import", "workflow:legacy:list", "旧工作流导入", "F", null, null, "workflow:legacy:import", null, 1),

            // ===== 阶段7 脚本引擎(沙箱/插件/调试/版本) =====
            new SeedMenu("PATH:/script", null, "脚本中心", "M", "/script", null, null, "Cpu", 9),
            new SeedMenu("script:def:list", "PATH:/script", "脚本管理", "C", "/script/index", "script/index", "script:def:list", "Document", 1),
            new SeedMenu("script:def:add", "script:def:list", "脚本新增", "F", null, null, "script:def:add", null, 1),
            new SeedMenu("script:def:edit", "script:def:list", "脚本修改", "F", null, null, "script:def:edit", null, 2),
            new SeedMenu("script:def:remove", "script:def:list", "脚本删除", "F", null, null, "script:def:remove", null, 3),
            new SeedMenu("script:def:rollback", "script:def:list", "版本回滚", "F", null, null, "script:def:rollback", null, 4),
            new SeedMenu("script:exec:run", "script:def:list", "调试运行", "F", null, null, "script:exec:run", null, 5),
            new SeedMenu("script:debug:list", "PATH:/script", "脚本调试", "C", "/script/debug", "script/debug", "script:exec:run", "VideoPlay", 2),
            // 阶段18c-1: 脚本线程管理(对齐老 develop/script/scriptThreadMgr 列表/中断; 复用调试运行权限点)
            new SeedMenu("script:thread:list", "PATH:/script", "脚本线程", "C", "/script/thread", "script/thread", "script:exec:run", "Monitor", 3),
            new SeedMenu("script:plugin:list", "PATH:/script", "插件中心", "C", "/script/plugin", "script/plugin", "script:plugin:list", "Grid", 4),
            new SeedMenu("script:plugin:import", "script:plugin:list", "旧插件导入", "F", null, null, "script:plugin:import", null, 1),

            // ===== 阶段9b-3 开放接口(旧 cmpp_interface 1010 条; 元数据/脚本模板/调用审计/运行时) =====
            new SeedMenu("open:interface:list", "PATH:/script", "开放接口", "C", "/openapi/interface", "openapi/interface/index", "open:interface:list", "Connection", 4),
            new SeedMenu("open:interface:add", "open:interface:list", "接口新增", "F", null, null, "open:interface:add", null, 1),
            new SeedMenu("open:interface:edit", "open:interface:list", "接口修改/脚本模板", "F", null, null, "open:interface:edit", null, 2),
            new SeedMenu("open:interface:remove", "open:interface:list", "接口删除", "F", null, null, "open:interface:remove", null, 3),
            new SeedMenu("open:interface:import", "open:interface:list", "旧接口导入", "F", null, null, "open:interface:import", null, 4),
            new SeedMenu("open:calllog:list", "open:interface:list", "调用日志查看", "F", null, null, "open:calllog:list", null, 5),

            // ===== 阶段9a 平台支撑(定时任务调度中心 + 监控指标时序) =====
            new SeedMenu("PATH:/platform", null, "平台支撑", "M", "/platform", null, null, "Tools", 8),
            new SeedMenu("schedule:task:list", "PATH:/platform", "定时任务", "C", "/platform/schedule", "schedule/task", "schedule:task:list", "Timer", 1),
            new SeedMenu("schedule:task:add", "schedule:task:list", "任务新增", "F", null, null, "schedule:task:add", null, 1),
            new SeedMenu("schedule:task:edit", "schedule:task:list", "任务修改/启停", "F", null, null, "schedule:task:edit", null, 2),
            new SeedMenu("schedule:task:remove", "schedule:task:list", "任务删除", "F", null, null, "schedule:task:remove", null, 3),
            new SeedMenu("schedule:task:run", "schedule:task:list", "立即执行", "F", null, null, "schedule:task:run", null, 4),
            new SeedMenu("schedule:monitor:view", "PATH:/platform", "监控指标", "C", "/platform/metric", "monitor/metric", "schedule:monitor:view", "DataLine", 2),

            // ===== 阶段9b-1 平台支撑(站内消息/公告; 节点环境复用系统管理-频道节点) =====
            new SeedMenu("message:list", "PATH:/platform", "站内消息", "C", "/platform/message", "message/notice", "message:list", "Bell", 3),
            new SeedMenu("message:add", "message:list", "消息发送", "F", null, null, "message:add", null, 1),
            new SeedMenu("message:edit", "message:list", "消息修改", "F", null, null, "message:edit", null, 2),
            new SeedMenu("message:remove", "message:list", "消息删除", "F", null, null, "message:remove", null, 3),

            // ===== 阶段9b-4 平台支撑(数据订阅: 数据源/订阅/推送审计/数据回放; 对齐旧 cmpp_source/cmpp_source_subscribe) =====
            new SeedMenu("sub:source:list", "PATH:/platform", "数据订阅", "C", "/platform/subscription", "subscription/source/index", "sub:source:list", "Promotion", 4),
            new SeedMenu("sub:source:add", "sub:source:list", "数据源新增", "F", null, null, "sub:source:add", null, 1),
            new SeedMenu("sub:source:edit", "sub:source:list", "数据源修改", "F", null, null, "sub:source:edit", null, 2),
            new SeedMenu("sub:source:remove", "sub:source:list", "数据源删除", "F", null, null, "sub:source:remove", null, 3),
            new SeedMenu("sub:source:import", "sub:source:list", "旧库导入", "F", null, null, "sub:source:import", null, 4),
            new SeedMenu("sub:sub:add", "sub:source:list", "订阅新增", "F", null, null, "sub:sub:add", null, 5),
            new SeedMenu("sub:sub:edit", "sub:source:list", "订阅修改/脚本", "F", null, null, "sub:sub:edit", null, 6),
            new SeedMenu("sub:sub:remove", "sub:source:list", "订阅删除", "F", null, null, "sub:sub:remove", null, 7),
            new SeedMenu("sub:sub:status", "sub:source:list", "订阅状态切换", "F", null, null, "sub:sub:status", null, 8),
            new SeedMenu("sub:sub:push", "sub:source:list", "测试推送/数据回放", "F", null, null, "sub:sub:push", null, 9),
            new SeedMenu("sub:pushlog:list", "sub:source:list", "推送审计日志", "F", null, null, "sub:pushlog:list", null, 10),

            // ===== 阶段9b-5a 搜索子域(旧 NewSearchAction/SearchHelper/SearchPlugin; 本地索引引擎, Solr 物理适配留阶段10) =====
            new SeedMenu("search:index:list", "PATH:/platform", "搜索索引", "C", "/platform/search", "search/index", "search:index:list", "Search", 5),
            new SeedMenu("search:index:add", "search:index:list", "索引新增", "F", null, null, "search:index:add", null, 1),
            new SeedMenu("search:index:edit", "search:index:list", "索引修改/重建", "F", null, null, "search:index:edit", null, 2),
            new SeedMenu("search:index:remove", "search:index:list", "索引删除", "F", null, null, "search:index:remove", null, 3)
    );

    @Override
    public void run(ApplicationArguments args) {
        boolean fresh = userMapper.selectCount(null) == 0;

        // 1. 空库: 默认节点
        SysNode node = null;
        if (fresh) {
            node = new SysNode();
            node.setNodeCode("19001");
            node.setNodeName("凤凰FM主生产(新库映射)");
            node.setDomain("ifm.ifeng.com");
            node.setEnv("prod");
            node.setStatus(0);
            node.setRemark("旧 cmpp_node 19001 迁移映射; 其余节点由迁移工具补齐");
            nodeMapper.insert(node);
        }

        // 2. 角色(幂等)
        SysRole adminRole = ensureRole("admin", "超级管理员", 1, "拥有全部权限(通配 *)");
        SysRole editorRole = ensureRole("editor", "内容编辑", 2, "内容/表单/资源编辑, 由角色管理页细化授权");

        // 3. 空库: 内置管理员并绑定 admin 角色
        if (fresh) {
            SysUser admin = new SysUser();
            admin.setNodeId(node.getId());
            admin.setUsername("admin");
            admin.setPassword(passwordEncoder.encode("Admin@123"));
            admin.setCnName("系统管理员");
            admin.setEmail("admin@cmpp.local");
            admin.setStatus(0);
            admin.setRemark("MVP 内置管理员, 首次登录后请立即修改密码");
            userMapper.insert(admin);

            SysUserRole userRole = new SysUserRole();
            userRole.setUserId(admin.getId());
            userRole.setRoleId(adminRole.getId());
            userRoleMapper.insert(userRole);
            log.info("[CMPP] 首次启动种子完成: admin / Admin@123 (请尽快修改)");
        }

        // 4. 幂等补齐默认用户组(对齐旧 cmpp_group: 开发人员/系统管理员/运营人员)
        ensureDefaultGroups();

        // 5. 每次启动幂等同步菜单 + admin/editor 角色绑定
        syncMenusAndBindings(adminRole, editorRole);
    }

    /** 按 role_code 幂等确保角色存在 */
    private SysRole ensureRole(String code, String name, int dataScope, String remark) {
        SysRole role = roleMapper.selectOne(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleCode, code).last("limit 1"));
        if (role != null) {
            return role;
        }
        SysRole r = new SysRole();
        r.setNodeId(0L);
        r.setRoleCode(code);
        r.setRoleName(name);
        r.setDataScope(dataScope);
        r.setStatus(0);
        r.setRemark(remark);
        roleMapper.insert(r);
        return r;
    }

    /**
     * 幂等补齐默认用户组(对齐旧 cmpp_group 前 3 行)。
     * 注意: 用户组是组织/业务分组(旧 cmpp_group), 与 RBAC 角色 sys_role 是两个维度;
     * admin 用户的系统权限仍来自 admin 角色(通配 *), 不依赖这里的"系统管理员"用户组。
     */
    private void ensureDefaultGroups() {
        String[][] defaults = {
                {"dev", "开发人员", "旧 cmpp_group id=1 迁移映射"},
                {"admin", "系统管理员", "旧 cmpp_group id=2 迁移映射(组织分组, 权限走 admin 角色)"},
                {"ops", "运营人员", "旧 cmpp_group id=3 迁移映射"}
        };
        for (String[] d : defaults) {
            Long cnt = userGroupMapper.selectCount(new LambdaQueryWrapper<SysUserGroup>()
                    .eq(SysUserGroup::getGroupCode, d[0]));
            if (cnt == null || cnt == 0) {
                SysUserGroup g = new SysUserGroup();
                g.setGroupCode(d[0]);
                g.setGroupName(d[1]);
                g.setRemark(d[2]);
                g.setStatus(0);
                userGroupMapper.insert(g);
            }
        }
    }

    /** 幂等 upsert 菜单, 并确保 admin 绑定全部菜单、editor 绑定基础查看权限 */
    private void syncMenusAndBindings(SysRole adminRole, SysRole editorRole) {
        cleanupLegacyMenus();
        Map<String, Long> keyToId = new HashMap<>();
        int inserted = 0, updated = 0;
        for (SeedMenu s : SEEDS) {
            Long parentId = (s.parentKey() == null) ? 0L : keyToId.get(s.parentKey());
            SysMenu exist = findMenu(s);
            if (exist == null) {
                SysMenu m = new SysMenu();
                m.setParentId(parentId == null ? 0L : parentId);
                m.setMenuName(s.name());
                m.setMenuType(s.type());
                m.setPath(s.path());
                m.setComponent(s.component());
                m.setPerms(s.perms());
                m.setIcon(s.icon());
                m.setSortNo(s.sortNo());
                m.setVisible(0);
                m.setStatus(0);
                menuMapper.insert(m);
                keyToId.put(s.key(), m.getId());
                inserted++;
            } else {
                exist.setParentId(parentId == null ? 0L : parentId);
                exist.setMenuName(s.name());
                exist.setMenuType(s.type());
                exist.setPath(s.path());
                exist.setComponent(s.component());
                exist.setPerms(s.perms());
                exist.setIcon(s.icon());
                exist.setSortNo(s.sortNo());
                exist.setVisible(0);
                exist.setStatus(0);
                menuMapper.updateById(exist);
                keyToId.put(s.key(), exist.getId());
                updated++;
            }
        }

        // admin 绑定全部菜单(幂等)
        bindAllMenus(adminRole.getId());

        // editor 绑定基础查看权限(幂等)
        for (String perms : new String[]{"dashboard:view", "form:def:list", "content:list", "workflow:def:list", "workflow:instance:list"}) {
            SysMenu m = menuMapper.selectOne(new LambdaQueryWrapper<SysMenu>().eq(SysMenu::getPerms, perms).last("limit 1"));
            if (m != null) {
                bindRoleMenu(editorRole.getId(), m.getId());
            }
        }
        log.info("[CMPP] 菜单同步完成: 新增 {} 条, 更新 {} 条; admin 角色已绑定全部菜单", inserted, updated);
    }

    /**
     * 清理阶段1 占位菜单: 旧"运行监控"(monitor:view -> /monitor -> 不存在的 monitor/index)
     * 已被阶段9a"平台支撑-监控指标"(schedule:monitor:view -> /platform/metric) 替代。
     * 仅删除该精确占位记录及其角色绑定, 不影响其他菜单。开发者: licx 2026-12。
     */
    private void cleanupLegacyMenus() {
        List<SysMenu> legacy = menuMapper.selectList(new LambdaQueryWrapper<SysMenu>()
                .eq(SysMenu::getPerms, "monitor:view")
                .eq(SysMenu::getPath, "/monitor"));
        for (SysMenu m : legacy) {
            roleMenuMapper.delete(new LambdaQueryWrapper<SysRoleMenu>().eq(SysRoleMenu::getMenuId, m.getId()));
            menuMapper.deleteById(m.getId());
            log.info("[CMPP] 清理阶段1占位菜单 monitor:view(/monitor) id={}", m.getId());
        }
    }

    /** 按 perms 优先、其次 path+type 查找已有菜单 */
    private SysMenu findMenu(SeedMenu s) {
        if (s.perms() != null && !s.perms().isBlank()) {
            return menuMapper.selectOne(new LambdaQueryWrapper<SysMenu>()
                    .eq(SysMenu::getPerms, s.perms()).last("limit 1"));
        }
        if (s.path() != null && !s.path().isBlank()) {
            return menuMapper.selectOne(new LambdaQueryWrapper<SysMenu>()
                    .eq(SysMenu::getPath, s.path()).eq(SysMenu::getMenuType, s.type()).last("limit 1"));
        }
        return null;
    }

    /** 给角色绑定全部菜单(缺失才插) */
    private void bindAllMenus(Long roleId) {
        Set<Long> bound = roleMenuMapper.selectList(new LambdaQueryWrapper<SysRoleMenu>()
                        .eq(SysRoleMenu::getRoleId, roleId)).stream()
                .map(SysRoleMenu::getMenuId).collect(Collectors.toSet());
        for (SysMenu menu : menuMapper.selectList(null)) {
            if (!bound.contains(menu.getId())) {
                bindRoleMenu(roleId, menu.getId());
            }
        }
    }

    /** 幂等绑定单个角色-菜单 */
    private void bindRoleMenu(Long roleId, Long menuId) {
        Long cnt = roleMenuMapper.selectCount(new LambdaQueryWrapper<SysRoleMenu>()
                .eq(SysRoleMenu::getRoleId, roleId).eq(SysRoleMenu::getMenuId, menuId));
        if (cnt != null && cnt > 0) {
            return;
        }
        SysRoleMenu rm = new SysRoleMenu();
        rm.setRoleId(roleId);
        rm.setMenuId(menuId);
        roleMenuMapper.insert(rm);
    }
}
