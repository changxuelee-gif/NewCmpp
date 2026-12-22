package com.cmpp.business.portal.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cmpp.business.content.entity.Content;
import com.cmpp.business.content.mapper.ContentMapper;
import com.cmpp.business.form.entity.FormData;
import com.cmpp.business.form.entity.FormDef;
import com.cmpp.business.form.service.FormService;
import com.cmpp.business.message.entity.PlatformMessage;
import com.cmpp.business.message.service.PlatformMessageService;
import com.cmpp.common.result.PageResult;
import com.cmpp.common.result.Result;
import com.cmpp.framework.datascope.DataScopeHelper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 运行时业务门户接口(阶段 9b-6b-2b)。
 * <p>
 * 开发者: licx 2026-12 全新重构。
 * </p>
 * <p>
 * 忠实旧系统 {@code RunTimeAuthorizationInterceptor} 的运行时语义: 运行时面向具体业务操作人员,
 * <b>登录即可访问</b>, 不挂设计时 {@code @SaCheckPermission} 功能权限(设计时 develop 仍走系统权限)。
 * 节点访问授权由 {@link DataScopeHelper#checkNodeAccessible} 作为安全底线始终生效(普通用户显式越权
 * nodeId 直接 10003); 行级 data_scope 受 {@code cmpp.node.isolation.enabled} 开关灰度控制(默认关闭)。
 * </p>
 * <p>
 * 待办审批复用既有 {@code /api/v1/workflow/tasks/todo|done|complete}(本就登录即可), 不在此重复实现。
 * 本控制器只承载运行时业务人员高频的: 可填报表单、表单提交、站内消息、节点内容/搜索。
 * </p>
 */
@Tag(name = "运行时门户-业务操作(登录即可)")
@RestController
@RequestMapping("/api/v1/portal/runtime")
@RequiredArgsConstructor
public class PortalRuntimeController {

    private final FormService formService;
    private final PlatformMessageService messageService;
    private final ContentMapper contentMapper;
    private final DataScopeHelper dataScopeHelper;

    @Operation(summary = "运行时-可填报表单分页(登录即可; 节点授权/数据范围在 FormService 内收口)")
    @GetMapping("/forms")
    public Result<PageResult<FormDef>> forms(@RequestParam(defaultValue = "1") long pageNum,
                                             @RequestParam(defaultValue = "10") long pageSize,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) Long nodeId) {
        // 运行时只暴露已发布表单(status=1), 草稿/未发布不进入业务填报;
        // pagePublishedForms 内部已接入 checkNodeAccessible + applyDataScope(9b-6b-2a)
        return Result.ok(formService.pagePublishedForms(pageNum, pageSize, keyword, nodeId));
    }

    @Operation(summary = "运行时-表单定义详情(填报渲染)")
    @GetMapping("/forms/{id}")
    public Result<FormDef> formDetail(@PathVariable Long id) {
        return Result.ok(formService.getForm(id));
    }

    @Operation(summary = "运行时-提交表单数据(按设计器 Schema 校验, 登录即可)")
    @PostMapping("/forms/{id}/submit")
    public Result<FormData> submitForm(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        FormData data = new FormData();
        data.setFormId(id);
        // 前端约定 body.dataJson 为字段值 JSON 字符串; 兼容直接传对象的情况
        Object dataJson = body == null ? null : body.get("dataJson");
        data.setDataJson(dataJson == null ? "{}" : String.valueOf(dataJson));
        if (body != null && body.get("nodeId") != null) {
            try {
                data.setNodeId(Long.valueOf(String.valueOf(body.get("nodeId"))));
            } catch (NumberFormatException ignore) {
                // 非法节点 ID 忽略, submitData 会回退到表单定义所属节点
            }
        }
        // submitData 内部: Schema 校验 -> 规范化 -> 补 nodeId/status=1 -> 落库 -> 钩子
        return Result.ok("提交成功", formService.submitData(data));
    }

    @Operation(summary = "运行时-当前节点有效消息/公告(登录即可)")
    @GetMapping("/messages")
    public Result<List<PlatformMessage>> messages(@RequestParam(required = false) Long nodeId,
                                                   @RequestParam(defaultValue = "20") int limit) {
        // 显式 nodeId 先过节点访问授权(安全底线); 不传则沿用会话当前节点, 不拦截
        dataScopeHelper.checkNodeAccessible(nodeId);
        return Result.ok(messageService.activeList(nodeId, limit));
    }

    @Operation(summary = "运行时-节点内容分页(默认按状态过滤; 节点授权/数据范围收口)")
    @GetMapping("/contents")
    public Result<PageResult<Content>> contents(@RequestParam(defaultValue = "1") long pageNum,
                                                 @RequestParam(defaultValue = "10") long pageSize,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) Integer status,
                                                 @RequestParam(required = false) Long nodeId) {
        return Result.ok(queryContents(pageNum, pageSize, keyword, status, nodeId, false));
    }

    @Operation(summary = "运行时-内容关键字搜索(标题/摘要/正文)")
    @GetMapping("/search")
    public Result<PageResult<Content>> search(@RequestParam(defaultValue = "1") long pageNum,
                                              @RequestParam(defaultValue = "10") long pageSize,
                                              @RequestParam(required = false) String keyword,
                                              @RequestParam(required = false) Long nodeId) {
        return Result.ok(queryContents(pageNum, pageSize, keyword, null, nodeId, true));
    }

    /**
     * 运行时内容查询公共逻辑: 节点授权校验 -> 条件拼装 -> 行级数据范围(灰度) -> 分页。
     * 与设计时 ContentController.page 保持同一套安全语义, 但不要求 content:list 功能权限。
     */
    private PageResult<Content> queryContents(long pageNum, long pageSize, String keyword,
                                              Integer status, Long nodeId, boolean searchMode) {
        dataScopeHelper.checkNodeAccessible(nodeId);
        Page<Content> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<Content> qw = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            if (searchMode) {
                qw.and(w -> w.like(Content::getTitle, keyword)
                        .or().like(Content::getSummary, keyword)
                        .or().like(Content::getContentHtml, keyword));
            } else {
                qw.like(Content::getTitle, keyword);
            }
        }
        if (status != null) {
            qw.eq(Content::getStatus, status);
        }
        if (nodeId != null) {
            qw.eq(Content::getNodeId, nodeId);
        }
        // 行级数据范围(开关默认关): scope=2 本节点 / scope=3 本人; admin 与 scope=1 不追加
        dataScopeHelper.applyDataScope(qw, nodeId, "node_id", "create_by");
        qw.orderByDesc(Content::getId);
        contentMapper.selectPage(page, qw);
        return PageResult.of(page);
    }
}
