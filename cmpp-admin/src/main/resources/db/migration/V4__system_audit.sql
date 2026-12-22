-- =====================================================================
-- CMPP 全新重构平台 V4 系统审计日志 (licx 2026-12)
-- 说明: 操作日志(sys_oper_log) + 登录日志(sys_login_log), 支撑可商用审计与安全追溯。
-- 主键由 MyBatis-Plus 雪花算法分配, 故不使用 AUTO_INCREMENT。
-- =====================================================================
SET NAMES utf8mb4;

-- ---------- 操作日志(由 @OperLog AOP 切面写入) ----------
CREATE TABLE IF NOT EXISTS sys_oper_log (
    id             BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    title          VARCHAR(128) DEFAULT NULL COMMENT '模块标题, 如 用户管理',
    business_type  VARCHAR(32)  DEFAULT 'OTHER' COMMENT '业务类型 OTHER/INSERT/UPDATE/DELETE/EXPORT/LOGIN/QUERY',
    method         VARCHAR(255) DEFAULT NULL COMMENT '调用方法 类名.方法名',
    request_method VARCHAR(16)  DEFAULT NULL COMMENT 'HTTP 方法 GET/POST/PUT/DELETE',
    request_url    VARCHAR(512) DEFAULT NULL COMMENT '请求 URI',
    request_param  MEDIUMTEXT   DEFAULT NULL COMMENT '请求参数 JSON(截断)',
    oper_user_id   BIGINT       DEFAULT NULL COMMENT '操作人用户ID',
    oper_name      VARCHAR(64)  DEFAULT NULL COMMENT '操作人账号',
    oper_ip        VARCHAR(64)  DEFAULT NULL COMMENT '操作 IP',
    status         TINYINT      DEFAULT 0 COMMENT '状态 0成功 1失败',
    error_msg      TEXT         DEFAULT NULL COMMENT '失败异常信息',
    cost_time      BIGINT       DEFAULT 0 COMMENT '耗时(毫秒)',
    oper_time      DATETIME     DEFAULT NULL COMMENT '操作时间',
    PRIMARY KEY (id),
    KEY idx_oper_time (oper_time),
    KEY idx_oper_user (oper_user_id),
    KEY idx_oper_title (title)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='操作日志';

-- ---------- 登录日志(登录成功/失败均记录) ----------
CREATE TABLE IF NOT EXISTS sys_login_log (
    id          BIGINT       NOT NULL COMMENT '主键(雪花ID)',
    username    VARCHAR(64)  DEFAULT NULL COMMENT '登录账号(失败时也记录)',
    user_id     BIGINT       DEFAULT NULL COMMENT '登录成功后的用户ID',
    ip          VARCHAR(64)  DEFAULT NULL COMMENT '登录 IP',
    location    VARCHAR(128) DEFAULT NULL COMMENT 'IP 归属地(预留, 离线库可后补)',
    browser     VARCHAR(128) DEFAULT NULL COMMENT '浏览器 UA 解析(预留)',
    os          VARCHAR(128) DEFAULT NULL COMMENT '操作系统 UA 解析(预留)',
    status      TINYINT      DEFAULT 0 COMMENT '状态 0成功 1失败',
    msg         VARCHAR(512) DEFAULT NULL COMMENT '提示信息(失败原因)',
    login_time  DATETIME     DEFAULT NULL COMMENT '登录时间',
    PRIMARY KEY (id),
    KEY idx_login_time (login_time),
    KEY idx_login_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录日志';
