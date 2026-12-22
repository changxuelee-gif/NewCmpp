package com.cmpp.business.runtimecompat.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 服务端代理安全配置(阶段14b · 安全重建旧 ProxyAction)。
 * <p>旧 ProxyAction 无鉴权、无白名单、直接服务端发起 HTTP 请求(SSRF 面)。
 * 新系统默认 {@code enabled=0} 关闭, 管理员显式开启并配置 host 白名单;
 * node_id=0 表示全局默认, 节点级配置优先。</p>
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("runtime_proxy_config")
public class ProxyConfig extends BaseEntity {

    /** 所属节点; 0=全局默认 */
    private Long nodeId;

    /** 配置名称 */
    private String configName;

    /** 0 关闭(默认) 1 启用 */
    private Integer enabled;

    /** 允许目标 host JSON 数组: 精确 / 后缀 .a.com / 通配 *.a.com / 可带端口 */
    private String allowedHosts;

    /** 允许 HTTP 方法, 逗号分隔 */
    private String allowedMethods;

    /** 连接超时毫秒 */
    private Integer connectTimeoutMs;

    /** 读取超时毫秒 */
    private Integer readTimeoutMs;

    /** 响应体最大字节 */
    private Integer maxBytes;

    /** 是否跟随重定向 0/1 */
    private Integer followRedirects;

    /** 是否允许内网/环回(仅本地联调, 生产必须 0) */
    private Integer allowPrivateNetwork;

    /** 旧 jhtml 入口是否允许匿名(默认 0 需登录) */
    private Integer allowAnonymous;

    /** 备注 */
    private String remark;
}
