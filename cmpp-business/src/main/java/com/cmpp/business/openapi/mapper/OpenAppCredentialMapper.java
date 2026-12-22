package com.cmpp.business.openapi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cmpp.business.openapi.entity.OpenAppCredential;
import org.apache.ibatis.annotations.Mapper;

/**
 * 开放接口应用凭证 Mapper(阶段14a 签名增强)。
 *
 * @author licx
 */
@Mapper
public interface OpenAppCredentialMapper extends BaseMapper<OpenAppCredential> {
}
