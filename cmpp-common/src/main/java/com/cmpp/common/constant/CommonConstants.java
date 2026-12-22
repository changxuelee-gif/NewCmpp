package com.cmpp.common.constant;

/**
 * 通用常量
 * <p>
 * 开发者: licx 2026-12 全新重构
 */
public final class CommonConstants {

    private CommonConstants() {
    }

    /** 请求头中的 Token 名称 */
    public static final String TOKEN_HEADER = "Authorization";
    /** Token 前缀 */
    public static final String TOKEN_PREFIX = "Bearer ";

    /** 默认频道节点 ID(阶段1 单节点演示, 对应旧 cmpp_node 19001 凤凰FM主生产的新库映射) */
    public static final Long DEFAULT_NODE_ID = 1L;

    /** 超级管理员角色编码 */
    public static final String ROLE_ADMIN = "admin";

    /** 验证码 Redis key 前缀 */
    public static final String CAPTCHA_REDIS_PREFIX = "cmpp:captcha:";
    /** 验证码有效期(秒) */
    public static final long CAPTCHA_EXPIRE_SECONDS = 300L;

    /** 登录用户 Redis/Sa-Token 会话中存放用户信息的 key */
    public static final String LOGIN_USER_KEY = "loginUser";

    /** 节点上下文请求头(前端切换节点后随请求携带, 对齐旧系统 /develop/index.jhtml?nodeId= 显式传参) */
    public static final String NODE_CONTEXT_HEADER = "X-Node-Id";
    /** Sa-Token 会话中当前节点(频道)ID 的 key(阶段9b-6) */
    public static final String SESSION_CURRENT_NODE_ID = "currentNodeId";
    /** 全部节点(管理员视角, 对齐旧系统 nodeId=0 全局/未指定) */
    public static final Long NODE_ID_ALL = 0L;

    // ===== 阶段9b-6b-2 数据权限/节点隔离会话快照(登录时由 cmpp-auth 写入, framework 只读) =====
    /** 会话 key: 当前用户最宽数据范围(1 全部 / 2 本节点 / 3 本人) */
    public static final String SESSION_DATA_SCOPE = "dataScope";
    /** 会话 key: 是否超级管理员(布尔快照, 供 framework 数据权限助手免查库) */
    public static final String SESSION_IS_ADMIN = "isAdmin";
    /** 会话 key: 授权节点 ID 集合(null=全部/admin; 空集合=无授权; 普通用户为回退/显式授权列表) */
    public static final String SESSION_AUTH_NODE_IDS = "authorizedNodeIds";
}
