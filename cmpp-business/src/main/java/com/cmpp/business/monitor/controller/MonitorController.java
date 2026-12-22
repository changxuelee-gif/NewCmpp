package com.cmpp.business.monitor.controller;

import com.cmpp.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运行监控接口(阶段1 轻量自检; 阶段3 接入 Actuator+Prometheus+Grafana)
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Tag(name = "运行监控")
@RestController
@RequestMapping("/api/v1/monitor")
public class MonitorController {

    @Operation(summary = "应用健康与 JVM/磁盘概览")
    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "UP");
        result.put("app", "cmpp-admin");
        result.put("version", "1.0.0-SNAPSHOT");
        result.put("time", LocalDateTime.now().toString());

        Runtime runtime = Runtime.getRuntime();
        Map<String, Object> jvm = new LinkedHashMap<>();
        jvm.put("javaVersion", System.getProperty("java.version"));
        jvm.put("processors", runtime.availableProcessors());
        jvm.put("jvmTotalMb", runtime.totalMemory() / 1024 / 1024);
        jvm.put("jvmFreeMb", runtime.freeMemory() / 1024 / 1024);
        jvm.put("jvmUsedMb", (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024);
        result.put("jvm", jvm);

        File disk = new File(".");
        Map<String, Object> diskMap = new LinkedHashMap<>();
        diskMap.put("totalGb", disk.getTotalSpace() / 1024 / 1024 / 1024);
        diskMap.put("freeGb", disk.getFreeSpace() / 1024 / 1024 / 1024);
        result.put("disk", diskMap);
        return Result.ok(result);
    }
}
