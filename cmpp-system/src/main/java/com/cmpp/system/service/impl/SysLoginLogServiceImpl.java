package com.cmpp.system.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.cmpp.system.entity.SysLoginLog;
import com.cmpp.system.mapper.SysLoginLogMapper;
import com.cmpp.system.service.SysLoginLogService;
import org.springframework.stereotype.Service;

/**
 * 登录日志服务实现
 * <p>开发者: licx 2026-12 全新重构</p>
 */
@Service
public class SysLoginLogServiceImpl extends ServiceImpl<SysLoginLogMapper, SysLoginLog> implements SysLoginLogService {
}
