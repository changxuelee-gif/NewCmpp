package com.cmpp.admin;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * CMPP 全新重构平台 - 后台管理启动类
 * <p>
 * 开发者: licx 2026-12 全新 greenfield 重构(脱离旧 com.ifeng/com.phtv 代码与缺失 jar)
 * 阶段1 模块化单体: 扫描 com.cmpp 下 auth/system/business 各域; 阶段3 可按边界拆分为独立服务(ADR-01)。
 *
 * @author licx
 */
@SpringBootApplication(scanBasePackages = "com.cmpp")
@MapperScan({
        "com.cmpp.system.mapper",
        "com.cmpp.business.form.mapper",
        "com.cmpp.business.form.xlist.mapper",
        "com.cmpp.business.content.mapper",
        "com.cmpp.business.resource.mapper",
        "com.cmpp.business.publish.mapper",
        "com.cmpp.business.workflow.mapper",
        "com.cmpp.business.script.mapper",
        "com.cmpp.business.schedule.mapper",
        "com.cmpp.business.message.mapper",
        "com.cmpp.business.openapi.mapper",
        "com.cmpp.business.runtimecompat.mapper",
        "com.cmpp.business.subscription.mapper",
        "com.cmpp.business.search.mapper"
})
public class CmppApplication {

    public static void main(String[] args) {
        SpringApplication.run(CmppApplication.class, args);
        System.out.println("""

                ====================================================
                  CMPP 全新重构平台启动成功 (licx 2026-12)
                  接口文档: http://localhost:8080/doc.html
                  默认账号: admin / Admin@123
                ====================================================
                """);
    }
}
