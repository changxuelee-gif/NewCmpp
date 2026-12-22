package com.cmpp.business.openapi.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.openapi.entity.OpenAppCredential;
import com.cmpp.business.openapi.mapper.OpenAppCredentialMapper;
import com.cmpp.business.openapi.service.OpenSignService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 开放接口应用凭证管理(阶段14a 签名增强 · 商用安全, 旧 CMPP 无此模块)。
 * <p>复用开放接口管理权限 open:interface:* , 不新增菜单权限种子; 明文 AppSecret 仅创建/重置时返回一次。</p>
 *
 * @author licx
 */
@Tag(name = "开放接口应用凭证(14a签名增强)")
@RestController
@RequestMapping("/api/v1/open/app-credentials")
@RequiredArgsConstructor
public class OpenAppCredentialController {

    private final OpenAppCredentialMapper credentialMapper;
    private final OpenSignService signService;
    private final ObjectMapper objectMapper;

    @Operation(summary = "凭证分页")
    @GetMapping("/page")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<PageResult<OpenAppCredential>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "10") long pageSize,
            @RequestParam(required = false) Long nodeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status) {
        LambdaQueryWrapper<OpenAppCredential> w = new LambdaQueryWrapper<>();
        if (nodeId != null) {
            w.eq(OpenAppCredential::getNodeId, nodeId);
        }
        if (status != null) {
            w.eq(OpenAppCredential::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(OpenAppCredential::getAppKey, keyword)
                    .or().like(OpenAppCredential::getAppName, keyword));
        }
        w.orderByDesc(OpenAppCredential::getId);
        Page<OpenAppCredential> page = credentialMapper.selectPage(new Page<>(pageNum, pageSize), w);
        page.getRecords().forEach(c -> c.setAppSecretCipher(null));
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "凭证详情(不回传密文)")
    @GetMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:list")
    public Result<OpenAppCredential> detail(@PathVariable Long id) {
        OpenAppCredential c = credentialMapper.selectById(id);
        if (c == null) {
            throw new IllegalArgumentException("凭证不存在: " + id);
        }
        c.setAppSecretCipher(null);
        return Result.ok(c);
    }

    @Operation(summary = "创建凭证(明文 AppSecret 仅本次返回)")
    @PostMapping
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:add")
    public Result<OpenAppCredential> create(@RequestBody Map<String, Object> body) {
        Long nodeId = body.get("nodeId") == null ? null : Long.valueOf(String.valueOf(body.get("nodeId")));
        String appName = body.get("appName") == null ? null : String.valueOf(body.get("appName"));
        String remark = body.get("remark") == null ? null : String.valueOf(body.get("remark"));
        Integer expireDays = body.get("expireDays") == null ? null
                : Integer.valueOf(String.valueOf(body.get("expireDays")));
        List<Long> allowed = null;
        Object allowedObj = body.get("allowedInterfaceIds");
        if (allowedObj instanceof List<?> list && !list.isEmpty()) {
            allowed = objectMapper.convertValue(list,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, Long.class));
        }
        OpenAppCredential created = signService.issue(nodeId, appName, allowed, expireDays, remark);
        return Result.ok(created);
    }

    @Operation(summary = "更新凭证元数据(不含密钥)")
    @PutMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<Void> update(@PathVariable Long id, @RequestBody OpenAppCredential body) {
        OpenAppCredential exist = credentialMapper.selectById(id);
        if (exist == null) {
            throw new IllegalArgumentException("凭证不存在: " + id);
        }
        if (body.getAppName() != null) {
            exist.setAppName(body.getAppName());
        }
        if (body.getStatus() != null) {
            exist.setStatus(body.getStatus());
        }
        if (body.getExpireTime() != null) {
            exist.setExpireTime(body.getExpireTime());
        }
        if (body.getAllowedInterfaceIds() != null) {
            exist.setAllowedInterfaceIds(body.getAllowedInterfaceIds());
        }
        if (body.getRemark() != null) {
            exist.setRemark(body.getRemark());
        }
        credentialMapper.updateById(exist);
        return Result.ok();
    }

    @Operation(summary = "删除凭证(逻辑删除)")
    @DeleteMapping("/{id}")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:remove")
    public Result<Void> delete(@PathVariable Long id) {
        credentialMapper.deleteById(id);
        return Result.ok();
    }

    @Operation(summary = "重置 AppSecret(旧密钥立即失效, 新明文仅返回一次)")
    @PostMapping("/{id}/reset-secret")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<OpenAppCredential> resetSecret(@PathVariable Long id) {
        return Result.ok(signService.resetSecret(id));
    }

    @Operation(summary = "启用/停用凭证")
    @PutMapping("/{id}/status")
    @cn.dev33.satoken.annotation.SaCheckPermission("open:interface:edit")
    public Result<Void> updateStatus(@PathVariable Long id, @RequestParam Integer status) {
        OpenAppCredential exist = credentialMapper.selectById(id);
        if (exist == null) {
            throw new IllegalArgumentException("凭证不存在: " + id);
        }
        if (status == null || (status != 0 && status != 1)) {
            throw new IllegalArgumentException("status 只能为 0 或 1");
        }
        exist.setStatus(status);
        credentialMapper.updateById(exist);
        return Result.ok();
    }
}
