package com.cmpp.system.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysNode;
import com.cmpp.system.entity.SysUserNode;
import com.cmpp.system.mapper.SysNodeMapper;
import com.cmpp.system.service.SysUserNodeService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 用户-节点授权管理(新系统安全增强层)
 * <p>开发者: licx 2026-12 全新重构</p>
 * 旧系统无独立用户-节点表(用户与节点解耦, 业务 nodeId 显式传参);
 * 本控制器在旧宽松语义上增加可选授权层: admin 全节点, 普通用户按 sys_user_node 授权, 无记录回退默认节点。
 */
@Tag(name = "系统管理-用户节点授权")
@RestController
@RequestMapping("/api/v1/system/user-nodes")
@RequiredArgsConstructor
public class SysUserNodeController {

    private final SysUserNodeService userNodeService;
    private final SysNodeMapper nodeMapper;

    @Operation(summary = "查询指定用户的节点授权记录")
    @GetMapping("/user/{userId}")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:user:list")
    public Result<List<SysUserNode>> listByUser(@PathVariable Long userId) {
        return Result.ok(userNodeService.listByUser(userId));
    }

    @Operation(summary = "全量覆盖分配用户可访问节点")
    @PutMapping("/user/{userId}")
    @cn.dev33.satoken.annotation.SaCheckPermission("system:user:edit")
    @OperLog(title = "用户节点授权", businessType = OperLogType.UPDATE)
    public Result<Void> assignUserNodes(@PathVariable Long userId, @RequestBody Map<String, List<Long>> body) {
        userNodeService.assignUserNodes(userId, body.get("nodeIds"));
        return Result.ok();
    }

    @Operation(summary = "当前登录用户可访问节点(登录即可, 供运行时/切换器)")
    @GetMapping("/my-nodes")
    public Result<List<SysNode>> myNodes() {
        long userId = StpUtil.getLoginIdAsLong();
        List<SysNode> all = nodeMapper.selectList(new LambdaQueryWrapper<SysNode>()
                .eq(SysNode::getStatus, 0).orderByAsc(SysNode::getId));
        return Result.ok(userNodeService.filterAccessibleNodes(userId, all));
    }
}
