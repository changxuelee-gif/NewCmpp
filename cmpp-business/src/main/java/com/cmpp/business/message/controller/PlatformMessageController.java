package com.cmpp.business.message.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.cmpp.business.message.entity.PlatformMessage;
import com.cmpp.business.message.service.PlatformMessageService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 平台支撑 - 站内消息 / 公告(阶段9b-1)。开发者: licx 2026-12。
 * 权限: message:list/add/edit/remove。
 */
@Tag(name = "平台支撑-站内消息")
@RestController
@RequestMapping("/api/v1/messages")
@RequiredArgsConstructor
public class PlatformMessageController {

    private final PlatformMessageService messageService;
    private final ObjectMapper objectMapper;

    @Operation(summary = "消息分页")
    @GetMapping("/page")
    @SaCheckPermission("message:list")
    public Result<PageResult<PlatformMessage>> page(@RequestParam(defaultValue = "1") long pageNum,
                                                    @RequestParam(defaultValue = "10") long pageSize,
                                                    @RequestParam(required = false) String title,
                                                    @RequestParam(required = false) Long nodeId,
                                                    @RequestParam(required = false) Integer status,
                                                    @RequestParam(required = false) Boolean activeOnly) {
        return Result.ok(messageService.page(pageNum, pageSize, title, nodeId, status, activeOnly));
    }

    @Operation(summary = "消息详情")
    @GetMapping("/{id}")
    @SaCheckPermission("message:list")
    public Result<PlatformMessage> detail(@PathVariable Long id) {
        return Result.ok(messageService.getById(id));
    }

    @Operation(summary = "发送消息")
    @PostMapping
    @SaCheckPermission("message:add")
    @OperLog(title = "站内消息", businessType = OperLogType.INSERT)
    public Result<Void> create(@RequestBody PlatformMessage msg) {
        messageService.send(msg);
        return Result.ok();
    }

    @Operation(summary = "修改消息")
    @PutMapping
    @SaCheckPermission("message:edit")
    @OperLog(title = "站内消息", businessType = OperLogType.UPDATE)
    public Result<Void> update(@RequestBody PlatformMessage msg) {
        messageService.update(msg);
        return Result.ok();
    }

    @Operation(summary = "删除消息")
    @DeleteMapping("/{id}")
    @SaCheckPermission("message:remove")
    @OperLog(title = "站内消息", businessType = OperLogType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        messageService.remove(id);
        return Result.ok();
    }

    @Operation(summary = "有效消息(按节点, 后台公告/前台拉取)")
    @GetMapping("/active")
    @SaCheckPermission("message:list")
    public Result<List<PlatformMessage>> active(@RequestParam(required = false) Long nodeId,
                                                @RequestParam(defaultValue = "20") int limit) {
        return Result.ok(messageService.activeList(nodeId, limit));
    }

    @Operation(summary = "旧 cmpp_message 幂等导入")
    @PostMapping("/import")
    @SaCheckPermission("message:add")
    public Result<Map<String, Object>> importLegacy(@RequestBody Map<String, Object> body) {
        Object raw = body == null ? null : body.get("items");
        List<PlatformMessage> items = objectMapper.convertValue(raw, new TypeReference<List<PlatformMessage>>() {
        });
        return Result.ok(messageService.importLegacy(items));
    }
}
