package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * ZIP 压缩插件(阶段18c-2)。JS 中以 {@code zip.xxx()} 调用。
 * <p>开发者: licx 2026-12。对齐老系统 {@code com.ifeng.cmpp.script.plugin.ZipPlugin} 的压缩/解压语义,
 * 但做了<b>安全分级增强</b>:</p>
 * <ul>
 *   <li>老插件基于服务器本地文件路径(unZip(path,charset) / unZip(path) 写盘), 脚本可触达文件系统,
 *       存在路径穿越/任意文件读写风险; 新插件改为<b>内存字节 + Base64 传输</b>, 不读写服务器磁盘,
 *       脚本只处理文本/Map, 适合接口数据打包、批量文本归档。</li>
 *   <li>解压设置条目数与单条目/总大小上限, 防 ZIP 炸弹(zip bomb)耗尽内存。</li>
 * </ul>
 *
 * <p>安全分级: 纯 JDK 内存计算, 无网络/文件/进程访问, 可在沙箱开放。</p>
 *
 * @author licx
 */
@Component
public class ZipPlugin implements ScriptPlugin {

    /** 解压最大条目数 */
    private static final int MAX_ENTRIES = 100;
    /** 单条目解压上限 10MB */
    private static final long MAX_ENTRY_BYTES = 10L * 1024 * 1024;
    /** 解压总字节上限 50MB */
    private static final long MAX_TOTAL_BYTES = 50L * 1024 * 1024;

    /** 压缩单个文本为 ZIP(Base64), 条目名固定 content.txt */
    public String zipText(String text) {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("content.txt", text == null ? "" : text);
        return zipFiles(files);
    }

    /** 压缩多个文本文件为 ZIP(Base64), key=条目名(文件名), value=文本内容 */
    public String zipFiles(Map<String, String> files) {
        if (files == null || files.isEmpty()) {
            return "";
        }
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> e : files.entrySet()) {
                String name = sanitizeEntryName(e.getKey());
                zos.putNextEntry(new ZipEntry(name));
                byte[] data = (e.getValue() == null ? "" : e.getValue()).getBytes(StandardCharsets.UTF_8);
                zos.write(data);
                zos.closeEntry();
            }
            zos.finish();
            return java.util.Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            throw new IllegalArgumentException("zipFiles 压缩失败: " + e.getMessage(), e);
        }
    }

    /** 解压 ZIP(Base64) 为首个文本条目内容(UTF-8); 无条目返回空串 */
    public String unzipText(String base64) {
        Map<String, String> all = unzipFiles(base64);
        return all.values().stream().findFirst().orElse("");
    }

    /** 解压 ZIP(Base64) 为 文件名→文本内容 的有序 Map(UTF-8), 带 zip bomb 防护 */
    public Map<String, String> unzipFiles(String base64) {
        Map<String, String> result = new LinkedHashMap<>();
        if (base64 == null || base64.isBlank()) {
            return result;
        }
        byte[] zipBytes;
        try {
            zipBytes = java.util.Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unzipFiles 输入不是合法 Base64: " + e.getMessage());
        }
        long total = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            int count = 0;
            while ((entry = zis.getNextEntry()) != null) {
                if (++count > MAX_ENTRIES) {
                    throw new IllegalArgumentException("ZIP 条目数超过上限 " + MAX_ENTRIES);
                }
                if (entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                long entryBytes = 0;
                while ((n = zis.read(buf)) != -1) {
                    entryBytes += n;
                    total += n;
                    if (entryBytes > MAX_ENTRY_BYTES) {
                        throw new IllegalArgumentException("ZIP 单条目超过上限 " + MAX_ENTRY_BYTES + " 字节");
                    }
                    if (total > MAX_TOTAL_BYTES) {
                        throw new IllegalArgumentException("ZIP 解压总大小超过上限 " + MAX_TOTAL_BYTES + " 字节");
                    }
                    out.write(buf, 0, n);
                }
                result.put(sanitizeEntryName(entry.getName()), out.toString(StandardCharsets.UTF_8));
                zis.closeEntry();
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("unzipFiles 解压失败: " + e.getMessage(), e);
        }
        return result;
    }

    /** 列出 ZIP(Base64) 内条目名(不解压内容), 便于脚本预检 */
    public List<String> listEntries(String base64) {
        List<String> names = new ArrayList<>();
        if (base64 == null || base64.isBlank()) {
            return names;
        }
        try (ZipInputStream zis = new ZipInputStream(
                new ByteArrayInputStream(java.util.Base64.getDecoder().decode(base64.trim())), StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                names.add(entry.getName());
                zis.closeEntry();
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("listEntries 失败: " + e.getMessage(), e);
        }
        return names;
    }

    /** 防路径穿越: 去掉条目名中的 ../ 与绝对路径前缀, 仅保留文件名部分 */
    private String sanitizeEntryName(String name) {
        if (name == null || name.isBlank()) {
            return "unnamed.txt";
        }
        String n = name.replace('\\', '/');
        int slash = n.lastIndexOf('/');
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        n = n.replace("..", "").trim();
        return n.isEmpty() ? "unnamed.txt" : n;
    }

    @Override
    public String code() {
        return "zip";
    }

    @Override
    public String name() {
        return "ZIP压缩插件";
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
        return "内存 ZIP 压缩/解压(Base64 传输, 不读写服务器磁盘): zipText/zipFiles/unzipText/unzipFiles/listEntries; 带条目数与大小上限防 zip bomb。";
    }
}
