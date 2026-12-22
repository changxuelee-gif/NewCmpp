package com.cmpp.framework.security;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import com.cmpp.framework.node.NodeContextInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 拦截器配置
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 阶段1: 除登录/验证码/接口文档/健康检查外, 全部接口要求登录;
 * 细粒度权限通过 @SaCheckPermission / @SaCheckRole 注解在 Controller 上声明,
 * 权限数据由 cmpp-system 的 StpInterfaceImpl 提供。
 * 阶段9b-6: 在登录校验之后追加节点上下文拦截器(仅解析 X-Node-Id/参数/会话, 不强制隔离)。
 * </p>
 */
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/**")
                .excludePathPatterns(
                        // 认证放行
                        "/api/v1/auth/login",
                        "/api/v1/auth/captcha",
                        // 接口文档
                        "/doc.html",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/webjars/**",
                        "/favicon.ico",
                        // 健康检查与错误页
                        "/actuator/health",
                        "/actuator/info",
                        "/error",
                        // 业务轻量自检(只读 JVM/磁盘概览), 供监控探针/负载均衡匿名探测
                        "/api/v1/monitor/health",
                        // 本地上传文件只读访问(封面/附件等); 上传写接口 /api/v1/resources/upload 仍需登录
                        "/upload/**",
                        // 阶段8 前台动态发布运行时: 匿名访问已发布页面(/p/{code} 与 /portal 按旧 URL 匹配)
                        "/p/**",
                        "/portal/**",
                        // 阶段9b-3 开放接口运行时: 匿名/可选登录(req_login=1 在服务内校验), 含旧 URL 兼容 /runtime/interface_{id}.jhtml
                        "/api/v1/open/runtime/**",
                        "/runtime/**"
                );

        // 阶段9b-6 节点(频道)上下文: 登录请求解析 X-Node-Id/参数/session 到 NodeContextHolder。
        // 注册在 SaInterceptor 之后, 未登录请求已被 SaInterceptor 拦截(放行路径内部再判 isLogin)。
        registry.addInterceptor(new NodeContextInterceptor())
                .addPathPatterns("/**");
    }
}
