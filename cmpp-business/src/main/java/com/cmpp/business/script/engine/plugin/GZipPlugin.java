package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * GZip 压缩插件(阶段18c-2)。JS 中以 {@code gzip.xxx()} 调用。
 * <p>开发者: licx 2026-12。对齐老系统 {@code com.ifeng.cmpp.script.plugin.GZipPlugin.compressData(String)}
 * 的 gzip 压缩能力; 老方法返回原始 byte[], Rhino 脚本侧不便处理, 新系统统一以 Base64 字符串进出,
 * 并补充解压方法(老插件仅有压缩)。纯 JDK 内存计算, 无文件/网络访问。</p>
 *
 * @author licx
 */
@Component
public class GZipPlugin implements ScriptPlugin {

    /** 压缩文本为 gzip 字节并 Base64 编码(对齐老 compressData, 返回值由 byte[] 改为 Base64 字符串) */
    public String compressData(String content) {
        return compress(content);
    }

    /** 压缩文本为 gzip(Base64) */
    public String compress(String text) {
        if (text == null) {
            return "";
        }
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             GZIPOutputStream gos = new GZIPOutputStream(baos)) {
            gos.write(text.getBytes(StandardCharsets.UTF_8));
            gos.finish();
            return java.util.Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            throw new IllegalArgumentException("gzip 压缩失败: " + e.getMessage(), e);
        }
    }

    /** 解压 gzip(Base64) 为 UTF-8 文本 */
    public String decompress(String base64) {
        if (base64 == null || base64.isBlank()) {
            return "";
        }
        byte[] raw;
        try {
            raw = java.util.Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("gzip 输入不是合法 Base64: " + e.getMessage());
        }
        try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(raw));
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            long total = 0;
            while ((n = gis.read(buf)) != -1) {
                total += n;
                if (total > 50L * 1024 * 1024) {
                    throw new IllegalArgumentException("gzip 解压结果超过 50MB 上限");
                }
                baos.write(buf, 0, n);
            }
            return baos.toString(StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("gzip 解压失败: " + e.getMessage(), e);
        }
    }

    @Override
    public String code() {
        return "gzip";
    }

    @Override
    public String name() {
        return "GZip压缩插件";
    }

    @Override
    public String category() {
        return "压缩";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "GZip 内存压缩/解压(Base64): compress/compressData/decompress; 解压带 50MB 上限。";
    }
}
