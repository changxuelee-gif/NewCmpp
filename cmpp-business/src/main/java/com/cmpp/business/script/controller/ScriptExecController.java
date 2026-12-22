package com.cmpp.business.script.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.business.script.dto.ScriptExecDTO;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.service.ScriptExecService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 脚本调试/运行接口(阶段7)。
 *
 * @author licx
 */
@Tag(name = "脚本调试运行(阶段7)")
@RestController
@RequestMapping("/api/v1/script/exec")
@RequiredArgsConstructor
public class ScriptExecController {

    private final ScriptExecService scriptExecService;

    @Operation(summary = "调试/运行脚本(沙箱执行, 落执行日志)")
    @PostMapping("/debug")
    public Result<ScriptExecLog> debug(@RequestBody ScriptExecDTO dto) {
        Long uid = StpUtil.getLoginIdAsLong();
        String uname = scriptExecService.resolveOperatorName(uid);
        return Result.ok(scriptExecService.execute(dto, uid, uname));
    }

    @Operation(summary = "执行日志分页")
    @GetMapping("/logs/page")
    public Result<PageResult<ScriptExecLog>> logs(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Long scriptId,
            @RequestParam(required = false) String status) {
        return Result.ok(scriptExecService.logs(pageNum, pageSize, scriptId, status));
    }
}
