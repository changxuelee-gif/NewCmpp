package com.cmpp.auth.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.cmpp.auth.dto.LoginDTO;
import com.cmpp.auth.dto.LoginVO;
import com.cmpp.auth.dto.UserInfoVO;
import com.cmpp.auth.service.AuthService;
import com.cmpp.auth.service.CaptchaService;
import com.cmpp.common.constant.CommonConstants;
import com.cmpp.common.exception.BusinessException;
import com.cmpp.common.result.ResultCode;
import com.cmpp.system.entity.SysLoginLog;
import com.cmpp.system.entity.SysUser;
import com.cmpp.system.service.SysLoginLogService;
import com.cmpp.system.service.SysUserService;
import com.cmpp.system.service.SysUserNodeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 认证服务实现
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 登录流程: 验证码 -> 账号存在性 -> 账号状态 -> 密码(BCrypt 优先, 兼容旧 16 位 MD5 前 16 位) -> Sa-Token 会话 -> 回写登录信息 -> 登录日志。
 * 阶段9b-6b-2c: 旧库 16 位哈希(32 位大写 MD5 截取前 16 位, 忠实复刻 cmpp_web AuthorityAction 第 442 行)
 *               兼容校验通过后立即升级为 BCrypt; 新库统一 BCrypt。
 * 阶段9b-6: 登录建立会话时写入 currentNodeId(默认用户归属节点), 并在 userinfo 返回当前节点上下文。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final SysUserService userService;
    private final PasswordEncoder passwordEncoder;
    private final CaptchaService captchaService;
    private final SysLoginLogService loginLogService;
    private final SysUserNodeService userNodeService;

    @Value("${cmpp.captcha.enabled:true}")
    private boolean captchaEnabled;

    /** 旧系统密码哈希形态: 32 位大写 MD5 截取前 16 位(十六进制); 与 BCrypt($2 开头 60 位)明确区分 */
    private static final Pattern LEGACY_MD5_PREFIX = Pattern.compile("^[0-9A-Fa-f]{16}$");

    @Override
    public LoginVO login(LoginDTO dto, String clientIp) {
        String username = dto.getUsername() == null ? null : dto.getUsername().trim();
        Long userId = null;
        try {
            // 1. 验证码(可配置关闭, 仅联调)
            if (captchaEnabled && !captchaService.validate(dto.getCaptchaKey(), dto.getCaptchaCode())) {
                throw new BusinessException(ResultCode.CAPTCHA_ERROR);
            }

            // 2. 账号查询(不区分"账号不存在/密码错误", 避免账号枚举)
            SysUser user = userService.findByUsername(username);
            if (user == null) {
                throw new BusinessException(ResultCode.LOGIN_FAILED);
            }

            // 3. 账号状态
            if (user.getStatus() != null && user.getStatus() == 1) {
                throw new BusinessException(ResultCode.ACCOUNT_DISABLED);
            }

            // 4. 密码校验: BCrypt 优先; 兼容旧系统 16 位大写 MD5 前 16 位
            String storedPassword = user.getPassword();
            boolean bcryptOk = passwordEncoder.matches(dto.getPassword(), storedPassword);
            boolean legacyOk = false;
            if (!bcryptOk && isLegacyHash(storedPassword)) {
                legacyOk = legacyMd5Prefix16(dto.getPassword()).equalsIgnoreCase(storedPassword);
            }
            if (!bcryptOk && !legacyOk) {
                throw new BusinessException(ResultCode.LOGIN_FAILED);
            }
            if (legacyOk) {
                // 旧哈希校验通过: 登录成功后立即升级为 BCrypt(迁移期平滑过渡, 升级后旧哈希不再保留)
                SysUser upgrade = new SysUser();
                upgrade.setId(user.getId());
                upgrade.setPassword(passwordEncoder.encode(dto.getPassword()));
                userService.updateById(upgrade);
                log.info("[CMPP] 旧版16位MD5哈希用户登录成功, 密码已升级BCrypt: userId={}, username={}",
                        user.getId(), user.getUsername());
            }

            // 5. Sa-Token 登录并建立会话
            StpUtil.login(user.getId());

            // 5.1 阶段9b-6 写入当前节点上下文: 默认取用户归属节点, 缺省回退系统默认节点; 可经切换接口变更
            // 阶段14g 一致性修复: 先算角色/授权快照, 再对普通用户做"登录节点授权归一化",
            // 避免 demo_ops 这类"sys_user.node_id 指向主节点(19001)、但 sys_user_node 仅授权子节点(19002)"
            // 的账号登录后 session 停在未授权主节点, 而 GET /current 又回退显示授权节点,
            // 造成前端切换器/X-Node-Id 头与 DataScopeHelper 会话口径不一致。
            List<String> roleCodes = userService.listRoleCodes(user.getId());
            boolean isAdmin = roleCodes.contains(CommonConstants.ROLE_ADMIN);
            int dataScope = isAdmin ? 1 : userService.maxDataScope(user.getId());
            List<Long> authorizedNodeIds = isAdmin ? null : userNodeService.listAuthorizedNodeIds(user.getId());

            Long loginNodeId = resolveLoginNodeId(user, isAdmin, authorizedNodeIds);
            StpUtil.getSession().set(CommonConstants.SESSION_CURRENT_NODE_ID, loginNodeId);

            // 5.2 阶段9b-6b-2 写入数据权限/节点授权会话快照(供 framework DataScopeHelper 免查库)
            StpUtil.getSession().set(CommonConstants.SESSION_IS_ADMIN, isAdmin);
            StpUtil.getSession().set(CommonConstants.SESSION_DATA_SCOPE, dataScope);
            if (!isAdmin) {
                // admin 授权集合为 null(全部), 无需写入; 普通用户写显式授权/默认回退列表
                StpUtil.getSession().set(CommonConstants.SESSION_AUTH_NODE_IDS, authorizedNodeIds);
            }

            // 6. 回写最近登录信息
            userService.updateLoginInfo(user.getId(), clientIp);
            userId = user.getId();

            recordLoginLog(username, userId, clientIp, 0, "登录成功");
            log.info("[CMPP] 用户登录成功: userId={}, username={}, ip={}, currentNodeId={}",
                    user.getId(), user.getUsername(), clientIp, loginNodeId);

            return LoginVO.builder()
                    .tokenName(StpUtil.getTokenName())
                    .tokenValue(StpUtil.getTokenValue())
                    .userId(user.getId())
                    .username(user.getUsername())
                    .cnName(user.getCnName())
                    .avatar(user.getAvatar())
                    .build();
        } catch (RuntimeException e) {
            // 登录失败也落登录日志(审计), 然后原样抛出由全局异常处理
            recordLoginLog(username, userId, clientIp, 1, e.getMessage());
            throw e;
        }
    }

    /**
     * 阶段14g: 计算登录时写入会话的当前节点 ID(授权归一化)。
     * <p>
     * 忠实旧系统"用户归属节点 + 节点授权"双口径, 仅在实现层补齐一致性:
     * <ul>
     *   <li>admin: 全节点视角, 会话节点仅作默认上下文(applyDataScope 对 admin 直接放行), 取用户归属节点/默认节点;</li>
     *   <li>普通用户归属节点在授权集合内(含无授权记录时宽松回退的归属节点): 保持归属节点;</li>
     *   <li>普通用户归属节点不在显式授权集(如主节点 19001 未授权、仅授权 19002): 归一到授权集首个节点,
     *       使登录即落在合法节点, 前端切换器、X-Node-Id 头与 DataScopeHelper scope=2 会话过滤三者一致;</li>
     *   <li>无任何授权且归属节点为空: 回退系统默认节点(后续由节点切换/管理员授权纠正)。</li>
     * </ul>
     * 授权集合口径与 {@link SysUserNodeService#listAuthorizedNodeIds(Long)} 完全一致
     * (显式授权严格; 无记录宽松回退 sys_user.node_id)。
     * </p>
     */
    private Long resolveLoginNodeId(SysUser user, boolean isAdmin, List<Long> authorizedNodeIds) {
        Long userNodeId = user.getNodeId() != null ? user.getNodeId() : CommonConstants.DEFAULT_NODE_ID;
        if (isAdmin) {
            return userNodeId;
        }
        if (authorizedNodeIds == null || authorizedNodeIds.isEmpty()) {
            return userNodeId;
        }
        if (authorizedNodeIds.contains(userNodeId)) {
            return userNodeId;
        }
        // 归属节点越权(不在显式授权集): 归一到首个授权节点, 避免会话停在未授权节点
        return authorizedNodeIds.get(0);
    }

    @Override
    public void logout() {
        StpUtil.logout();
    }

    @Override
    public UserInfoVO currentUserInfo() {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userService.getById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        List<String> roles = userService.listRoleCodes(userId);

        UserInfoVO vo = new UserInfoVO();
        vo.setUserId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setCnName(user.getCnName());
        vo.setAvatar(user.getAvatar());
        vo.setNodeId(user.getNodeId());
        vo.setRoles(roles);
        vo.setPermissions(userService.listPermissions(userId));
        vo.setDataScope(userService.maxDataScope(userId));

        // 阶段9b-6 当前节点上下文: 优先会话(切换后), 回退用户默认节点, 再回退系统默认节点
        Long currentNodeId = null;
        Object sessionNode = StpUtil.getSession().get(CommonConstants.SESSION_CURRENT_NODE_ID);
        if (sessionNode != null) {
            try {
                currentNodeId = Long.valueOf(String.valueOf(sessionNode));
            } catch (NumberFormatException ignore) {
                currentNodeId = null;
            }
        }
        if (currentNodeId == null) {
            currentNodeId = user.getNodeId() != null ? user.getNodeId() : CommonConstants.DEFAULT_NODE_ID;
        }
        vo.setCurrentNodeId(currentNodeId);
        // 阶段9b-6b-2: 可切换节点 = admin, 或普通用户被授权节点数 > 1(与 NodeContextController 收口一致)
        boolean isAdmin = roles != null && roles.contains(CommonConstants.ROLE_ADMIN);
        boolean nodeSwitchable = isAdmin;
        if (!isAdmin) {
            List<Long> authorized = userNodeService.listAuthorizedNodeIds(userId);
            nodeSwitchable = authorized != null && authorized.size() > 1;
        }
        vo.setNodeSwitchable(nodeSwitchable);
        return vo;
    }

    @Override
    public void changePassword(String oldPassword, String newPassword) {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userService.getById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED);
        }
        // 改密校验同样兼容旧 16 位哈希(正常登录后已升级 BCrypt, 此处为兜底)
        if (!passwordMatches(oldPassword, user.getPassword())) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "原密码不正确");
        }
        if (StrUtil.isBlank(newPassword) || newPassword.length() < 6) {
            throw new BusinessException(ResultCode.PARAM_ERROR, "新密码长度至少 6 位");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(newPassword));
        userService.updateById(update);
        log.info("[CMPP] 用户修改密码成功: userId={}, username={}", userId, user.getUsername());

        // 安全增强: 改密后踢掉该账号其他在线会话(保留当前请求 token), 防止旧会话继续可用
        kickOtherSessions(userId, StpUtil.getTokenValue());
    }

    /** 判断库中密码是否为旧 16 位 MD5 哈希形态 */
    private boolean isLegacyHash(String stored) {
        return stored != null && LEGACY_MD5_PREFIX.matcher(stored).matches();
    }

    /**
     * 计算旧系统密码哈希: 32 位 MD5(大写) 取前 16 位。
     * 忠实复刻 cmpp_web/src/main/java/com/ifeng/cmpp/action/AuthorityAction.java 第 442 行:
     * {@code String password1 = MD5.encode(password).substring(0,16);}
     * 其中 util/MD5.encode 输出 32 位大写十六进制。
     */
    private String legacyMd5Prefix16(String rawPassword) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(rawPassword.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(32);
            for (byte b : digest) {
                int v = b & 0xFF;
                if (v < 16) {
                    hex.append('0');
                }
                hex.append(Integer.toHexString(v));
            }
            return hex.toString().toUpperCase().substring(0, 16);
        } catch (Exception e) {
            throw new BusinessException(ResultCode.ERROR, "旧密码哈希计算异常");
        }
    }

    /** 密码校验: BCrypt 优先, 兼容旧 16 位 MD5 前 16 位(大小写不敏感, 旧库为大写) */
    private boolean passwordMatches(String rawPassword, String storedPassword) {
        if (rawPassword == null || storedPassword == null) {
            return false;
        }
        if (passwordEncoder.matches(rawPassword, storedPassword)) {
            return true;
        }
        return isLegacyHash(storedPassword)
                && legacyMd5Prefix16(rawPassword).equalsIgnoreCase(storedPassword);
    }

    /**
     * 踢掉指定用户除当前 token 外的所有在线会话(内存 DAO 单实例; 接 sa-token-redis 后同样适用)。
     * 单个 token 解析/踢除失败不影响改密主流程。
     */
    private void kickOtherSessions(Long userId, String currentToken) {
        try {
            List<String> rawKeys = StpUtil.searchTokenValue("", 0, 500, false);
            for (String rawKey : rawKeys) {
                String token = stripTokenPrefix(rawKey);
                try {
                    Object loginId = StpUtil.getLoginIdByToken(token);
                    if (loginId != null
                            && String.valueOf(loginId).equals(String.valueOf(userId))
                            && !token.equals(currentToken)) {
                        StpUtil.kickoutByTokenValue(token);
                    }
                } catch (Exception ignore) {
                    // 单个会话异常忽略
                }
            }
        } catch (Exception e) {
            log.warn("[CMPP] 改密后清理旧会话失败(不影响改密): {}", e.getMessage());
        }
    }

    /** 从 Sa-Token 存储 key(Authorization:login:token:xxx) 剥离纯 tokenValue */
    private String stripTokenPrefix(String rawKey) {
        if (rawKey == null) {
            return null;
        }
        int idx = rawKey.lastIndexOf(":token:");
        return idx >= 0 ? rawKey.substring(idx + ":token:".length()) : rawKey;
    }

    /** 写登录日志, 失败不影响登录主流程 */
    private void recordLoginLog(String username, Long userId, String ip, int status, String msg) {
        try {
            SysLoginLog loginLog = new SysLoginLog();
            loginLog.setUsername(username);
            loginLog.setUserId(userId);
            loginLog.setIp(ip);
            loginLog.setStatus(status);
            loginLog.setMsg(StrUtil.maxLength(msg, 500));
            loginLog.setLoginTime(LocalDateTime.now());
            loginLogService.save(loginLog);
        } catch (Exception e) {
            log.warn("[CMPP] 登录日志写入失败: {}", e.getMessage());
        }
    }
}
