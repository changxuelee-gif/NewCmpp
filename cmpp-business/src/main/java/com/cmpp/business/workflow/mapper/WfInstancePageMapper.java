package com.cmpp.business.workflow.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 流程实例监控分页只读 Mapper(阶段14h, 开发者 licx 2026-12)。
 * <p>
 * 背景: 流程实例主数据在 Flowable 引擎表 {@code ACT_HI_PROCINST}, 不在 MyBatis-Plus
 * 业务表, 阶段14e 之前只能 {@code historyService.list()} 全量拉取后在 JVM 内过滤/分页,
 * 且对全部命中实例逐条 N+1 富化(挂起态/当前任务)。阶段14h 将"节点/发起人/关键词筛选 +
 * 计数 + 当前页 ID"下推到 SQL, 仅当前页实例再经 Flowable API 取回并复用 instanceRow 富化。
 * <p>
 * 节点归属口径与 {@code WorkflowServiceImpl.resolveNodeIdByPdId} 完全一致:
 * {@code wf_process_ext.process_def_id -> node_id}(取该定义最早一条未删除扩展,
 * 对齐 MyBatis-Plus {@code selectOne(...).last("limit 1")})。
 * <p>
 * 本 Mapper 不直接读取 Sa-Token 会话: 节点/发起人过滤值由 Service 层按
 * "显式 nodeId / scope=2 当前节点 / scope=3 发起人" 算好后传入, 保持数据访问层纯粹、可单测。
 *
 * @author licx
 */
@Mapper
public interface WfInstancePageMapper {

    /**
     * 统计满足过滤条件的历史流程实例总数(与 {@link #selectInstancePageIds} 共用同一 WHERE 片段)。
     *
     * @param nodeFilter        最终节点过滤值; null 表示不按节点过滤(admin/开关关/scope1/快照缺失)
     * @param startUserFilter  发起人过滤值(scope=3 当前用户 ID 字符串); null/空 表示不过滤
     * @param keyword           已 trim 的关键词(匹配业务键/实例名/流程定义名); null/空 表示不过滤
     * @return 总数
     */
    long countInstancePage(@Param("nodeFilter") Long nodeFilter,
                           @Param("startUserFilter") String startUserFilter,
                           @Param("keyword") String keyword);

    /**
     * 分页查询当前页实例 ID(按开始时间倒序、ID 倒序保证分页稳定)。
     *
     * @param offset   偏移量 = (pageNum-1)*pageSize
     * @param pageSize 每页条数
     * @return 当前页流程实例 ID 列表(有序)
     */
    List<String> selectInstancePageIds(@Param("nodeFilter") Long nodeFilter,
                                        @Param("startUserFilter") String startUserFilter,
                                        @Param("keyword") String keyword,
                                        @Param("offset") long offset,
                                        @Param("pageSize") long pageSize);
}
