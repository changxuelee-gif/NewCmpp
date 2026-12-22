package com.cmpp.framework.aspect;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.cmpp.framework.annotation.OperLog;
import com.cmpp.framework.spi.OperLogRecorder;
import com.cmpp.framework.spi.OperLogRecord;
import com.cmpp.framework.web.IpUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 操作日志切面
 * <p>
 * 开发者: licx 2026-12 全新重构
 * 环绕标注 {@link OperLog} 的 Controller 方法, 采集请求/操作人/耗时/异常,
 * 通过 {@link OperLogRecorder} SPI 落库; 日志失败绝不影响主业务。
 * </p>
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperLogAspect {

    private final ObjectProvider<OperLogRecorder> recorderProvider;

    @Around("@annotation(com.cmpp.framework.annotation.OperLog)")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        MethodSignature signature = (MethodSignature) pjp.getSignature();
        OperLog operLog = signature.getMethod().getAnnotation(OperLog.class);

        long start = System.currentTimeMillis();
        OperLogRecord record = new OperLogRecord();
        record.setTitle(operLog.title());
        record.setBusinessType(operLog.businessType().name());
        record.setMethod(signature.getDeclaringTypeName() + "." + signature.getName());
        record.setOperTime(LocalDateTime.now());

        HttpServletRequest request = currentRequest();
        if (request != null) {
            record.setRequestUrl(request.getRequestURI());
            record.setRequestMethod(request.getMethod());
            record.setOperIp(IpUtils.getClientIp(request));
            record.setRequestParam(extractArgs(pjp.getArgs()));
        }

        // 操作人(未登录场景如登录接口则留空)
        try {
            record.setOperUserId(StpUtil.getLoginIdAsLong());
            record.setOperName(StpUtil.getLoginIdAsString());
        } catch (Exception ignore) {
            // 未登录或无会话, 忽略
        }

        Object result;
        try {
            result = pjp.proceed();
            record.setStatus(0);
            return result;
        } catch (Throwable ex) {
            record.setStatus(1);
            record.setErrorMsg(StrUtil.maxLength(ex.getMessage(), 2000));
            throw ex;
        } finally {
            record.setCostTime(System.currentTimeMillis() - start);
            try {
                OperLogRecorder recorder = recorderProvider.getIfAvailable();
                if (recorder != null) {
                    recorder.record(record);
                }
            } catch (Exception ex) {
                log.warn("[OperLog] 操作日志落库失败(不影响业务): {}", ex.getMessage());
            }
        }
    }

    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : attrs.getRequest();
    }

    /** 提取可序列化参数, 跳过 request/response/文件等不可 JSON 化对象, 并截断长度 */
    private String extractArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return null;
        }
        List<Object> safe = new ArrayList<>();
        for (Object arg : args) {
            if (arg == null) {
                continue;
            }
            if (arg instanceof HttpServletRequest
                    || arg instanceof jakarta.servlet.ServletResponse
                    || arg instanceof MultipartFile
                    || arg instanceof org.springframework.web.multipart.MultipartFile[]) {
                safe.add("[skipped]");
                continue;
            }
            safe.add(arg);
        }
        try {
            return StrUtil.maxLength(JSONUtil.toJsonStr(safe), 4000);
        } catch (Exception e) {
            return "[参数序列化失败]";
        }
    }
}
