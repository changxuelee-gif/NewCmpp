package com.cmpp.business.script.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.engine.thread.ScriptThreadState;
import com.cmpp.business.script.service.ScriptExecService;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.Result;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 脚本线程管理接口(阶段18c-1)。
 * <p>开发者: licx 2026-12。忠实对齐老系统 {@code com.ifeng.cmpp.action.script.ScriptThreadAction}
 * (develop/script/scriptThreadMgr!list/interrupt):</p>
 * <ul>
 *   <li>{@code list} 老系统按 nodeId 过滤本节点运行线程, 并在 daemon 节点间 HTTP 合并(远程归 #49);</li>
 *   <li>{@code interrupt} 老系统支持逗号分隔批量 skey, 置协作式 Interrupted 状态;</li>
 *   <li>新系统在单体节点内以 {@link com.cmpp.business.script.engine.thread.ScriptThreadRegistry}
 *       实现列表/详情/异步提交/批量中断, 并叠加节点数据权限(DataScopeHelper)。</li>
 * </ul>
 *
 * <p>权限: 复用脚本调试运行权限点 {@code script:exec:run}(能调试运行脚本即可查看/停止其线程),
 * 后端注解为最终安全防线; 普通用户仅能操作授权节点内的线程, admin 可看全部。</p>
 *
 * @author licx
 */
@Tag(name = "脚本线程管理(阶段18c-1)")
@RestController
@RequestMapping("/api/v1/script/threads")
@RequiredArgsConstructor
public class ScriptThreadController {

    private final ScriptExecService scriptExecService;
    private final DataScopeHelper dataScopeHelper;

    @Operation(summary = "异步提交脚本执行(返回线程 key, 可轮询/中断)")
    @SaCheckPermission("script:exec:run")
    @PostMapping("/submit")
    public Result<ScriptThreadState> submit(@RequestBody ScriptExecDTO dto) {
        Long uid = StpUtil.getLoginIdAsLong();
        String uname = scriptExecService.resolveOperatorName(uid);
        // 节点授权: 普通用户显式 nodeId 必须在授权集合内(不传则用会话当前节点)
        if (!dataScopeHelper.isAdmin()) {
            Long effective = dataScopeHelper.effectiveNodeId(dto.getNodeId());
            dataScopeHelper.checkNodeAccessible(effective);
            dto.setNodeId(effective);
        }
        return Result.ok(scriptExecService.submitAsync(dto, uid, uname));
    }

    @Operation(summary = "脚本线程列表(按节点过滤; includeFinished 含结束保留期线程)")
    @SaCheckPermission("script:exec:run")
    @GetMapping("/list")
    public Result<List<ScriptThreadState>> list(
            @RequestParam(required = false) Long nodeId,
            @RequestParam(defaultValue = "false") boolean includeFinished) {
        Long effectiveNodeId = nodeId;
        if (!dataScopeHelper.isAdmin()) {
            effectiveNodeId = dataScopeHelper.effectiveNodeId(nodeId);
            dataScopeHelper.checkNodeAccessible(effectiveNodeId);
        }
        return Result.ok(scriptExecService.listThreads(effectiveNodeId, includeFinished));
    }

    @Operation(summary = "脚本线程详情(含源码/输出/结果)")
    @SaCheckPermission("script:exec:run")
    @GetMapping("/{key}")
    public Result<ScriptThreadState> detail(@PathVariable String key) {
        ScriptThreadState state = scriptExecService.getThread(key);
        if (state == null) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND, "脚本线程不存在或已被清理: " + key);
        }
        if (!dataScopeHelper.isAdmin()) {
            dataScopeHelper.checkNodeAccessible(state.getNodeId());
        }
        return Result.ok(state);
    }

    @Operation(summary = "中断脚本线程(支持逗号分隔批量 key)")
    @SaCheckPermission("script:exec:run")
    @PostMapping("/interrupt")
    public Result<Map<String, Object>> interrupt(@RequestParam String keys) {
        if (keys == null || keys.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "keys 不能为空");
        }
        String uname = scriptExecService.resolveOperatorName(StpUtil.getLoginIdAsLong());
        // 中断前逐 key 做节点归属校验, 防止普通用户中断他节点线程
        if (!dataScopeHelper.isAdmin()) {
            for (String raw : keys.split(",")) {
                String k = raw.trim();
                if (k.isEmpty()) {
                    continue;
                }
                ScriptThreadState s = scriptExecService.getThread(k);
                if (s != null) {
                    dataScopeHelper.checkNodeAccessible(s.getNodeId());
                }
            }
        }
        int hit = scriptExecService.interruptThreads(keys, uname);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("hit", hit);
        data.put("keys", keys);
        return Result.ok(data);
    }

    @Operation(summary = "当前运行中线程数(前端轮询角标)")
    @SaCheckPermission("script:exec:run")
    @GetMapping("/running-count")
    public Result<Map<String, Object>> runningCount() {
        // 复用 list 统计运行中(不含结束态), 节点口径与 list 一致
        Long nodeId = null;
        if (!dataScopeHelper.isAdmin()) {
            nodeId = dataScopeHelper.effectiveNodeId(null);
        }
        long running = scriptExecService.listThreads(nodeId, false).size();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("running", running);
        return Result.ok(data);
    }
}
