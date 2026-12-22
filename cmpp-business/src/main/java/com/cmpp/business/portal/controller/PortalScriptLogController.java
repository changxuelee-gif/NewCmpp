package com.cmpp.business.portal.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.script.entity.ScriptExecLog;
import com.cmpp.business.script.mapper.ScriptExecLogMapper;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.common.result.ResultCode;
import com.cmpp.framework.datascope.DataScopeHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 运行时脚本执行日志接口(阶段18b)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * </p>
 * <p>
 * 忠实对齐老系统运行时脚本日志页 {@code runtime/script/searchlog.ftl} 与
 * {@code runtime!getScriptLog/searchScriptLog}(ScriptAction 内 LogPlugin.getLogText):
 * 按节点 + 脚本 + 时间范围 + 关键词 + 状态检索脚本执行日志。老系统返回文本日志片段,
 * 新系统阶段7 已将 DEBUG/RUN 执行结构化落库 {@code scr_script_exec_log}, 本控制器在实现层
 * 提供分页/详情查询, 查询维度与操作链保持一致。
 * </p>
 * <p>
 * 安全语义与 {@link PortalRuntimeController}/{@link PortalResourceController} 一致:
 * <ul>
 *   <li>登录即可访问, 不挂设计时 {@code script:exec:run} 等功能权限(运行时业务人员可查本节点脚本日志);</li>
 *   <li>admin 显式 nodeId 按节点过滤、不传看全部; 普通用户强制收敛到授权节点(显式越权 10003, 不传用会话当前节点);</li>
 *   <li>详情按日志 nodeId 做归属校验, 防止越权查看他节点脚本执行内容。</li>
 * </ul>
 * 历史归档(isHistory)在老系统为读取日志文件, 新系统在线表即全量执行日志; 旧日志文件迁移/归档列入后续批次。
 * </p>
 */
@Tag(name = "运行时门户-脚本执行日志(登录即可)")
@RestController
@RequestMapping("/api/v1/portal/runtime/script-logs")
@RequiredArgsConstructor
public class PortalScriptLogController {

    private final ScriptExecLogMapper execLogMapper;
    private final DataScopeHelper dataScopeHelper;

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Operation(summary = "运行时-脚本执行日志分页(节点授权; 时间/关键词/状态筛选)")
    @GetMapping("/page")
    public Result<PageResult<ScriptExecLog>> page(
            @RequestParam(defaultValue = "1") long pageNum,
            @RequestParam(defaultValue = "12") long pageSize,
            @RequestParam(required = false) Long nodeId,
            @RequestParam(required = false) Long scriptId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String triggerType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String beginTime,
            @RequestParam(required = false) String endTime) {

        LambdaQueryWrapper<ScriptExecLog> qw = new LambdaQueryWrapper<>();

        // 节点收口:
        //  - admin 显式 nodeId: 该节点 + 未归属历史日志(node_id IS NULL, 阶段7 调试日志无节点列) 均可见;
        //    admin 不传 nodeId(全部视角): 不加节点条件, 看全部;
        //  - 普通用户: 强制收敛到授权节点(显式越权 10003, 不传用会话当前节点), 且不放宽 NULL 历史。
        if (dataScopeHelper.isAdmin()) {
            if (nodeId != null) {
                qw.and(w -> w.eq(ScriptExecLog::getNodeId, nodeId).or().isNull(ScriptExecLog::getNodeId));
            }
        } else {
            Long effectiveNodeId = dataScopeHelper.effectiveNodeId(nodeId);
            dataScopeHelper.checkNodeAccessible(effectiveNodeId);
            qw.eq(ScriptExecLog::getNodeId, effectiveNodeId);
        }

        if (scriptId != null) {
            qw.eq(ScriptExecLog::getScriptId, scriptId);
        }
        if (StringUtils.hasText(status)) {
            qw.eq(ScriptExecLog::getStatus, status.trim().toUpperCase());
        }
        if (StringUtils.hasText(triggerType)) {
            qw.eq(ScriptExecLog::getTriggerType, triggerType.trim().toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            // 对齐老系统关键词检索脚本日志全文: 覆盖脚本编码/返回结果/控制台输出/错误信息
            qw.and(w -> w.like(ScriptExecLog::getScriptCode, kw)
                    .or().like(ScriptExecLog::getResultText, kw)
                    .or().like(ScriptExecLog::getErrorMessage, kw)
                    .or().like(ScriptExecLog::getStdoutText, kw));
        }
        LocalDateTime begin = parseTime(beginTime);
        LocalDateTime end = parseTime(endTime);
        if (begin != null) {
            qw.ge(ScriptExecLog::getCreateTime, begin);
        }
        if (end != null) {
            qw.le(ScriptExecLog::getCreateTime, end);
        }
        qw.orderByDesc(ScriptExecLog::getId);

        Page<ScriptExecLog> page = execLogMapper.selectPage(new Page<>(pageNum, pageSize), qw);
        return Result.ok(PageResult.of(page));
    }

    @Operation(summary = "运行时-脚本执行日志详情(节点归属校验)")
    @GetMapping("/{id}")
    public Result<ScriptExecLog> detail(@PathVariable Long id) {
        ScriptExecLog log = execLogMapper.selectById(id);
        if (log == null) {
            throw new BusinessException(ResultCode.FILE_NOT_FOUND, "脚本执行日志不存在");
        }
        // 普通用户仅可查看本节点日志(nodeId 为空的历史日志对普通用户不可见); admin 放行全部
        if (!dataScopeHelper.isAdmin()) {
            dataScopeHelper.checkNodeAccessible(log.getNodeId());
        }
        return Result.ok(log);
    }

    private LocalDateTime parseTime(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String t = text.trim();
        try {
            // 兼容 yyyy-MM-dd 与 yyyy-MM-dd HH:mm:ss
            if (t.length() == 10) {
                return LocalDateTime.parse(t + " 00:00:00", DT);
            }
            return LocalDateTime.parse(t.replace('T', ' '), DT);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "时间格式应为 yyyy-MM-dd HH:mm:ss");
        }
    }
}
