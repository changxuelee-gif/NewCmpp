package com.cmpp.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.common.result.Result;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.annotation.OperLogType;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.service.SysUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 在线用户(基于 Sa-Token 会话)
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 当前 Sa-Token 使用内存 DAO, 单实例可查; 多实例部署时接入 sa-token-redis 后天然支持集群在线列表。
 * 注意: StpUtil.searchTokenValue 返回的是带前缀的完整存储 key(如 Authorization:login:token:xxx),
 * 必须剥离 ":token:" 前缀得到纯 tokenValue, 才能用于 getLoginIdByToken / kickoutByTokenValue。
 * </p>
 */
@Slf4j
@Tag(name = "系统管理-在线用户")
@RestController
@RequestMapping("/api/v1/system/online")
@RequiredArgsConstructor
public class OnlineController {

    private final SysUserService userService;

    @Operation(summary = "在线用户列表")
    @GetMapping("/list")
    @SaCheckPermission("system:online:list")
    public Result<List<Map<String, Object>>> list() {
        List<Map<String, Object>> result = new ArrayList<>();
        String currentToken = StpUtil.getTokenValue();
        List<String> rawKeys;
        try {
            // keyword 传空串表示全量; start/size 分页, sortType=false 不排序
            rawKeys = StpUtil.searchTokenValue("", 0, 500, false);
        } catch (Exception e) {
            log.warn("搜索在线 Token 失败: {}", e.getMessage());
            return Result.ok(result);
        }
        for (String rawKey : rawKeys) {
            // 剥离存储 key 前缀, 得到纯 tokenValue
            String token = stripTokenPrefix(rawKey);
            try {
                Object loginId = StpUtil.getLoginIdByToken(token);
                if (loginId == null) {
                    continue;
                }
                Long userId = Long.valueOf(loginId.toString());
                SysUser user = userService.getById(userId);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("tokenValue", token);
                row.put("tokenMasked", maskToken(token));
                row.put("userId", userId);
                row.put("username", user == null ? String.valueOf(userId) : user.getUsername());
                row.put("cnName", user == null ? null : user.getCnName());
                row.put("current", token.equals(currentToken));
                // 会话创建时间(登录时间)
                try {
                    row.put("loginTime", StpUtil.getTokenSessionByToken(token).getCreateTime());
                } catch (Exception ignore) {
                    row.put("loginTime", null);
                }
                // 阶段16 对齐旧根页卡片「运行时-使用人数」(runtime/online!list.jhtml?url=runtimeIndex_nodeId<nodeId>):
                // 旧系统按运行时心跳 url key 统计节点在线数; 新系统 Sa-Token 会话在切换节点时写入
                // SESSION_CURRENT_NODE_ID(见 NodeContextController.switchCurrent), 这里读出该用户
                // account 会话中的当前节点, 供根页卡片按 nodeId 聚合在线人数。
                // 注意: 这是"当前会话切换到该节点"的近似口径, 非旧系统运行时页面心跳; 未切换节点的会话为 null。
                row.put("nodeId", readSessionNodeId(userId));
                result.add(row);
            } catch (Exception e) {
                // 单个 token 异常不影响整体列表
                log.debug("解析在线 token 失败: {}", e.getMessage());
            }
        }
        return Result.ok(result);
    }

    @Operation(summary = "强踢指定 Token 下线")
    @DeleteMapping("/{tokenValue}")
    @SaCheckPermission("system:online:kick")
    @OperLog(title = "在线用户", businessType = OperLogType.DELETE)
    public Result<Void> kickout(@PathVariable String tokenValue) {
        StpUtil.kickoutByTokenValue(tokenValue);
        return Result.ok();
    }

    /**
     * 从 Sa-Token 存储 key 中剥离出纯 tokenValue。
     * 存储 key 形如 {@code Authorization:login:token:<uuid>}, 取最后一个 {@code :token:} 之后的部分。
     */
    private String stripTokenPrefix(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        int idx = rawKey.lastIndexOf(":token:");
        return idx >= 0 ? rawKey.substring(idx + ":token:".length()) : rawKey;
    }

    private String maskToken(String token) {
        if (token == null || token.length() <= 8) {
            return "****";
        }
        return token.substring(0, 4) + "****" + token.substring(token.length() - 4);
    }

    /**
     * 读取指定登录用户 account 会话中的当前节点 ID(阶段16 节点在线人数统计)。
     * 对其他 token 用 getSessionByLoginId 取其账号会话; 任何异常(会话不存在/未登录)返回 null, 不影响在线列表。
     */
    private Long readSessionNodeId(Long userId) {
        try {
            Object value = StpUtil.getSessionByLoginId(userId).get(
                    com.cmpp.common.constant.CommonConstants.SESSION_CURRENT_NODE_ID);
            return value == null ? null : Long.valueOf(String.valueOf(value));
        } catch (Exception e) {
            return null;
        }
    }
}
