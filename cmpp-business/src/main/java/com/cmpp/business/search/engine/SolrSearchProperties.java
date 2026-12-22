package com.cmpp.business.search.engine;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Solr 物理搜索引擎配置(阶段 10d)。
 * <p>
 * 开发者: licx 2026-12 全新重构 CMPP。
 * 忠实背景: 旧系统搜索由 {@code com.ifeng.cmpp.searchCloud.SearchService_V3}(SolrCloud,
 * CloudSolrClient/HttpSolrClient) 对接节点 public/privateSearchHosts, core/collection 命名
 * {@code nodeId_{nodeId}_from_{formId|content}}; 新系统在 9b-5a 本地引擎基础上, 以
 * <b>JDK HttpClient + Solr HTTP REST</b> 实现 {@link SolrSearchEngine}, 不引入重型 SolrJ 依赖,
 * 无 Solr 时默认关闭、优雅降级, 不影响 LOCAL 引擎与既有冒烟。
 * </p>
 * <p>
 * 配置前缀 {@code cmpp.search.solr}, 环境变量可覆盖, 例如
 * {@code CMPP_SOLR_ENABLED=true}、{@code CMPP_SOLR_BASE_URL=http://solr:8983/solr}。
 * 节点级 {@code search_index.search_host} 非空时优先于全局 default-base-url(对齐旧节点搜索主机)。
 * </p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "cmpp.search.solr")
public class SolrSearchProperties {

    /** 总开关, 默认 false: 关闭时 SOLR 引擎不发任何请求, 测试/运行时返回带提示的空页。 */
    private boolean enabled = false;

    /** 全局 Solr HTTP 基址(含 /solr context), 节点 searchHost 为空时使用; Solr9 默认 8983。 */
    private String defaultBaseUrl = "http://127.0.0.1:8983/solr";

    /** SolrCloud ZooKeeper 地址(仅作台账/未来 SolrJ 直连预留; HTTP REST 模式不使用)。 */
    private String zkHost = "";

    /**
     * collection 名前缀(兼容旧 V3 的 {@code nodeName_} 前缀)。
     * 新系统 coreName 已含 nodeId(如 nodeId_19001_from_content), 默认不再加前缀;
     * 若迁移旧 SolrCloud 集合且旧集合带节点前缀, 在此配置(如 demo_)。
     */
    private String collectionPrefix = "";

    /** 建立连接超时(毫秒)。 */
    private int connectTimeoutMs = 3000;

    /** 读取超时(毫秒), Solr 查询/写入超时。 */
    private int readTimeoutMs = 8000;

    /** 可选 Basic Auth 用户名(Solr 开启鉴权时)。 */
    private String username = "";

    /** 可选 Basic Auth 密码。 */
    private String password = "";

    /** 写入后 commitWithin(毫秒), 0 表示立即 commit; 对齐旧系统 add 后 commit 的语义。 */
    private int commitWithinMs = 1000;
}
