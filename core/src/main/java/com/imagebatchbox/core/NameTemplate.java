package com.imagebatchbox.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Safe, deterministic filename template expansion. */
public final class NameTemplate {
    private static final Pattern TOKEN = Pattern.compile("\\{([a-zA-Z0-9_]+)}");
    private static final Pattern INVALID = Pattern.compile("[\\\\/:*?\"<>|\\p{Cntrl}]");

    private NameTemplate() {}

    public static String render(String template, Map<String, String> variables) {
        if (template == null || template.trim().isEmpty()) {
            throw new IllegalArgumentException("Filename template is empty");
        }
        Map<String, String> safeVars = variables == null ? Collections.emptyMap() : variables;
        Matcher matcher = TOKEN.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String value = safeVars.getOrDefault(matcher.group(1), "");
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return sanitize(result.toString());
    }

    public static String sanitize(String value) {
        String cleaned = INVALID.matcher(value == null ? "" : value).replaceAll("_")
                .trim().replaceAll("^[. ]+|[. ]+$", "");
        if (cleaned.isEmpty() || cleaned.equals(".") || cleaned.equals("..")) return "image";
        if (cleaned.length() > 120) cleaned = cleaned.substring(0, 120);
        return cleaned;
    }

    public static Map<String, String> variables(String name, int index, String date,
                                                 int width, int height, String format,
                                                 String hash8) {
        Map<String, String> values = new HashMap<>();
        values.put("name", name == null ? "image" : name);
        values.put("index", String.format(java.util.Locale.ROOT, "%04d", index));
        values.put("date", date == null ? "" : date);
        values.put("width", Integer.toString(width));
        values.put("height", Integer.toString(height));
        values.put("format", format == null ? "" : format.toLowerCase(java.util.Locale.ROOT));
        values.put("hash8", hash8 == null ? "" : hash8.substring(0, Math.min(8, hash8.length())));
        return values;
    }
}
