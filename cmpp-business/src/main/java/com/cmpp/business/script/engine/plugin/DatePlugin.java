package com.cmpp.business.script.engine.plugin;

import com.cmpp.business.script.engine.ScriptPlugin;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/**
 * 日期插件(阶段7)。JS 中以 {@code date.format(...)} / {@code date.now()} 调用。
 *
 * @author licx
 */
@Component
public class DatePlugin implements ScriptPlugin {

    public String now() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    public String today() {
        return LocalDate.now().toString();
    }

    public String format(String pattern) {
        String p = (pattern == null || pattern.isBlank()) ? "yyyy-MM-dd HH:mm:ss" : pattern;
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern(p));
    }

    public String formatDateTime(LocalDateTime time, String pattern) {
        if (time == null) {
            return "";
        }
        String p = (pattern == null || pattern.isBlank()) ? "yyyy-MM-dd HH:mm:ss" : pattern;
        return time.format(DateTimeFormatter.ofPattern(p));
    }

    /** 日期偏移: 正数向后, 负数向前, unit 支持 days/months/years/hours/minutes */
    public String offset(String baseText, long amount, String unit, String pattern) {
        String p = (pattern == null || pattern.isBlank()) ? "yyyy-MM-dd HH:mm:ss" : pattern;
        LocalDateTime base;
        try {
            base = (baseText == null || baseText.isBlank())
                    ? LocalDateTime.now()
                    : LocalDateTime.parse(baseText, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        } catch (Exception e) {
            base = LocalDateTime.now();
        }
        ChronoUnit cu = switch (unit == null ? "days" : unit.toLowerCase()) {
            case "months" -> ChronoUnit.MONTHS;
            case "years" -> ChronoUnit.YEARS;
            case "hours" -> ChronoUnit.HOURS;
            case "minutes" -> ChronoUnit.MINUTES;
            default -> ChronoUnit.DAYS;
        };
        return base.plus(amount, cu).format(DateTimeFormatter.ofPattern(p));
    }

    @Override
    public String code() {
        return "date";
    }

    @Override
    public String name() {
        return "日期插件";
    }

    @Override
    public String category() {
        return "工具";
    }

    @Override
    public String scope() {
        return "common,form,list,interf,subscribe,task,process,other";
    }

    @Override
    public String description() {
        return "当前时间/日期格式化/日期偏移(days/months/years/hours/minutes)。";
    }
}
