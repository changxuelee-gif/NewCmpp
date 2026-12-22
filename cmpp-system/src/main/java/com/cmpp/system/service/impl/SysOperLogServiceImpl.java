package com.cmpp.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.system.entity.SysOperLog;
import com.cmpp.system.mapper.SysOperLogMapper;
import com.cmpp.system.service.SysOperLogService;
import org.springframework.stereotype.Service;

/**
 * 操作日志服务实现
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Service
public class SysOperLogServiceImpl extends ServiceImpl<SysOperLogMapper, SysOperLog> implements SysOperLogService {
}
