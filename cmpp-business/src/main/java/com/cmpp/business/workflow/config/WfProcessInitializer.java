package com.cmpp.business.workflow.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cmpp.business.workflow.entity.WfProcessExt;
import com.cmpp.business.workflow.mapper.WfProcessExtMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 工作流演示流程初始化器 (licx 2026-12 阶段2)
 * <p>
 * 启动时幂等确保内置 employee_approval 流程已部署, 并在 wf_process_ext 写业务扩展记录。
 * 即使 Flowable 自动部署(classpath:/processes/)未生效, 这里也会手动从 classpath 兜底部署。
 *
 * @author licx
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WfProcessInitializer implements ApplicationRunner {

    private final RepositoryService repositoryService;
    private final WfProcessExtMapper processExtMapper;

    /** 与 employee-approval.bpmn20.xml 中 process id 一致 */
    private static final String DEMO_KEY = "employee_approval";
    private static final String DEMO_NAME = "员工入职审批流(演示)";
    private static final String BPMN_RESOURCE = "processes/employee-approval.bpmn20.xml";
    /** 演示流程绑定的表单(阶段2 员工入职登记), 仅用于业务关联展示 */
    private static final Long DEMO_FORM_ID = 2133228420422983682L;
    private static final Long DEMO_NODE_ID = 2133218849516236802L;

    @Override
    public void run(ApplicationArguments args) {
        try {
            ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                    .processDefinitionKey(DEMO_KEY).latestVersion().singleResult();
            if (pd == null) {
                // 兜底: 手动部署 classpath 下的 BPMN
                try (InputStream in = new ClassPathResource(BPMN_RESOURCE).getInputStream()) {
                    String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    repositoryService.createDeployment()
                            .name(DEMO_NAME)
                            .addString(DEMO_KEY + ".bpmn20.xml", xml)
                            .deploy();
                    pd = repositoryService.createProcessDefinitionQuery()
                            .processDefinitionKey(DEMO_KEY).latestVersion().singleResult();
                    log.info("[工作流] 演示流程手动部署成功 key={} version={}", DEMO_KEY, pd == null ? null : pd.getVersion());
                }
            }
            if (pd != null) {
                ensureExt(pd);
            }
        } catch (Exception e) {
            // 初始化失败不阻断应用启动(Flowable 表/依赖异常时仍可访问其他模块)
            log.error("[工作流] 演示流程初始化失败(不影响主应用启动): {}", e.getMessage(), e);
        }
    }

    /** 幂等写 wf_process_ext */
    private void ensureExt(ProcessDefinition pd) {
        WfProcessExt ext = processExtMapper.selectOne(new LambdaQueryWrapper<WfProcessExt>()
                .eq(WfProcessExt::getProcessKey, DEMO_KEY).last("limit 1"));
        boolean isNew = ext == null;
        if (isNew) {
            ext = new WfProcessExt();
            ext.setProcessKey(DEMO_KEY);
            ext.setStatus(1);
            ext.setFormId(DEMO_FORM_ID);
            ext.setNodeId(DEMO_NODE_ID);
        }
        ext.setProcessDefId(pd.getId());
        ext.setProcessName(DEMO_NAME);
        ext.setVersion(pd.getVersion());
        ext.setDeployId(pd.getDeploymentId());
        if (isNew) {
            processExtMapper.insert(ext);
        } else {
            processExtMapper.updateById(ext);
        }
        log.info("[工作流] 演示流程扩展记录就绪 id={} defId={} v{}", ext.getId(), pd.getId(), pd.getVersion());
    }
}
