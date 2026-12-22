package com.cmpp.business.openapi.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cmpp.common.entity.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 开放接口应用凭证(阶段14a 签名鉴权 · 商用增强, 旧系统无此表)。
 * <p>调用方在请求头携带 X-App-Key/X-Timestamp/X-Nonce/X-Sign; 服务端用 appSecret 重算 HMAC-SHA256。
 * appSecret 库内仅存 AES/GCM 密文 {@link #appSecretCipher}, 明文 {@link #appSecret} 仅在创建/重置时一次性回传。</p>
 *
 * @author licx
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("open_app_credential")
public class OpenAppCredential extends BaseEntity {

    /** 所属节点 */
    private Long nodeId;

    /** 调用方 AppKey(请求头 X-App-Key) */
    private String appKey;

    /** AppSecret 的 AES/GCM 密文(Base64, 含 IV) */
    private String appSecretCipher;

    /** 应用名称 */
    private String appName;

    /** 0 停用 1 启用 */
    private Integer status;

    /** 过期时间(空=永不过期) */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime expireTime;

    /** 允许调用的 open_interface.id JSON 数组(空=全部) */
    private String allowedInterfaceIds;

    /** 备注 */
    private String remark;

    /** 明文 AppSecret, 不入库, 仅创建/重置响应时一次性返回 */
    @TableField(exist = false)
    private String appSecret;
}
