package com.example.Back_end.util;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.web.multipart.MultipartFile;

public final class LogSanitizer {
    private static final Set<String> SECRET = Set.of("password", "newpassword", "oldpassword", "token", "accesstoken", "refreshtoken", "jwt", "secret", "authorization", "otp", "authenticationcode");
    private static final Pattern EMAIL = Pattern.compile("^([^@])[^@]*(@.+)$");
    private LogSanitizer() {}

    public static String sanitize(Object value) {
        try { return truncate(format(value, null, 0)); } catch (Exception ignored) { return "[unavailable]"; }
    }
    private static String format(Object value, String field, int depth) {
        if (value == null) return "null";
        if (field != null && SECRET.contains(field.toLowerCase(Locale.ROOT))) return "***";
        if (value instanceof MultipartFile f) return "MultipartFile{name=%s,type=%s,size=%d}".formatted(f.getOriginalFilename(), f.getContentType(), f.getSize());
        if (value instanceof byte[] || value instanceof java.io.InputStream || value instanceof jakarta.servlet.ServletRequest || value instanceof jakarta.servlet.ServletResponse || value instanceof org.springframework.validation.BindingResult) return value.getClass().getSimpleName();
        if (value instanceof CharSequence s) return maskText(field, s.toString());
        if (value instanceof Number || value instanceof Boolean || value instanceof UUID || value.getClass().isEnum()) return value.toString();
        if (depth > 2) return value.getClass().getSimpleName();
        if (value instanceof Map<?, ?> map) { var out = new LinkedHashMap<>(); map.forEach((k,v) -> out.put(String.valueOf(k), format(v, String.valueOf(k), depth + 1))); return out.toString(); }
        if (value instanceof Collection<?> c) return c.stream().limit(20).map(v -> format(v, null, depth + 1)).toList().toString();
        if (value.getClass().isArray()) { int n = Math.min(Array.getLength(value), 20); var out = new ArrayList<>(); for (int i=0;i<n;i++) out.add(format(Array.get(value,i), null, depth+1)); return out.toString(); }
        String id = readId(value); return value.getClass().getSimpleName() + (id == null ? "" : "{id=" + id + "}");
    }
    private static String readId(Object value) { try { Field f=value.getClass().getDeclaredField("id"); f.setAccessible(true); Object id=f.get(value); return id == null ? null : String.valueOf(id); } catch (Exception ignored) { return null; } }
    private static String maskText(String field, String value) { if (field != null && field.toLowerCase(Locale.ROOT).contains("email")) return EMAIL.matcher(value).replaceFirst("$1***$2"); if (field != null && field.toLowerCase(Locale.ROOT).contains("phone")) return value.length() > 4 ? value.substring(0, Math.min(3,value.length())) + "******" + value.substring(value.length()-3) : "***"; return value; }
    private static String truncate(String value) { return value.length() > 500 ? value.substring(0, 500) + "...(truncated)" : value; }
}
