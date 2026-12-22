package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * XML 解析插件(阶段18c-2)。JS 中以 {@code xml.xxx()} 调用。
 * <p>开发者: licx 2026-12。对齐老系统 {@code com.ifeng.cmpp.script.plugin.XMLPlugin} 的 XML 解析/XPath 诉求
 * (老系统基于 dom4j 有状态 Document + initDoc/getList), 新系统改用 <b>JDK 内置 DOM + XPath</b>,
 * 每次调用独立解析、无共享 Document(异步线程池下更安全), 并默认禁用 DTD/外部实体以防 XXE。</p>
 *
 * <p>安全分级: 纯 JDK 解析, 不触网(外部实体已禁)/不读文件; 解析输入来自脚本参数, 可在沙箱开放。
 * 老系统的命名空间 Map 初始化、节点增删改等写操作未在本批迁移(脚本侧只读解析为主), 列入后续批次。</p>
 *
 * @author licx
 */
@Component
public class XmlPlugin implements ScriptPlugin {

    /** XML 特殊字符转义 */
    public String escape(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '&' -> sb.append("&amp;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&apos;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    /** XML 实体反转义(支持 5 个预定义实体与数字字符引用) */
    public String unescape(String text) {
        if (text == null) {
            return "";
        }
        String s = text.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
        // 数字实体 &#NN; / &#xHH;
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '&' && i + 1 < s.length() && s.charAt(i + 1) == '#') {
                int semi = s.indexOf(';', i + 2);
                if (semi > 0) {
                    try {
                        String num = s.substring(i + 2, semi);
                        int code = num.startsWith("x") || num.startsWith("X")
                                ? Integer.parseInt(num.substring(1), 16) : Integer.parseInt(num);
                        out.append((char) code);
                        i = semi + 1;
                        continue;
                    } catch (NumberFormatException ignore) {
                        // 非法实体原样保留
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /** 解析 XML 并返回全部文本节点拼接(去标签后的纯文本) */
    public String parseText(String xml) {
        Document doc = parse(xml);
        return collectText(doc.getDocumentElement());
    }

    /** XPath 求值为字符串(匹配首个节点的文本; 无匹配返回空串) */
    public String xpath(String xml, String expression) {
        Document doc = parse(xml);
        try {
            XPath xp = XPathFactory.newInstance().newXPath();
            Object result = xp.evaluate(expression, doc, XPathConstants.STRING);
            return result == null ? "" : String.valueOf(result);
        } catch (Exception e) {
            throw new IllegalArgumentException("xpath 求值失败(" + expression + "): " + e.getMessage(), e);
        }
    }

    /** XPath 求值为字符串列表(匹配节点集, 每个节点取文本内容) */
    public List<String> xpathList(String xml, String expression) {
        Document doc = parse(xml);
        List<String> list = new ArrayList<>();
        try {
            XPath xp = XPathFactory.newInstance().newXPath();
            NodeList nodes = (NodeList) xp.evaluate(expression, doc, XPathConstants.NODESET);
            for (int i = 0; i < nodes.getLength(); i++) {
                Node n = nodes.item(i);
                list.add(n.getTextContent() == null ? "" : n.getTextContent().trim());
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("xpathList 求值失败(" + expression + "): " + e.getMessage(), e);
        }
        return list;
    }

    /** 安全解析 XML: 禁用 DTD/外部实体/外部 DTD, 开启安全处理 */
    private Document parse(String xml) {
        if (xml == null || xml.isBlank()) {
            throw new IllegalArgumentException("XML 内容不能为空");
        }
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(false);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            DocumentBuilder builder = f.newDocumentBuilder();
            return builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalArgumentException("XML 解析失败: " + e.getMessage(), e);
        }
    }

    private String collectText(Node node) {
        StringBuilder sb = new StringBuilder();
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                sb.append(child.getNodeValue());
            } else if (child.getNodeType() == Node.ELEMENT_NODE) {
                sb.append(collectText(child));
            }
        }
        return sb.toString();
    }

    @Override
    public String code() {
        return "xml";
    }

    @Override
    public String name() {
        return "XML解析插件";
    }

    @Override
    public String category() {
        return "文本";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "XML 转义/反转义、安全解析取文本、XPath/xpathList(禁用外部实体防 XXE, 无状态)。";
    }
}
