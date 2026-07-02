package com.ecommerce.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class ToolOutputSanitizer {

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "token", "apikey", "api_key", "secret", "password", "authorization", "cookie", "phone", "mobile", "email", "address"
    );
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?86[- ]?)?1[3-9]\\d{9}(?!\\d)");
    private static final Pattern BEARER = Pattern.compile("(?i)bearer\\s+[a-z0-9._~+/=-]{12,}");

    private final PromptInjectionGuard promptInjectionGuard;
    private final boolean enabled;
    private final int maxStringChars;

    public ToolOutputSanitizer(
            PromptInjectionGuard promptInjectionGuard,
            @Value("${app.mcp.output-sanitizer.enabled:true}") boolean enabled,
            @Value("${app.mcp.output-sanitizer.max-string-chars:1000}") int maxStringChars) {
        this.promptInjectionGuard = promptInjectionGuard;
        this.enabled = enabled;
        this.maxStringChars = Math.max(100, Math.min(maxStringChars, 5000));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> sanitize(Map<String, Object> output) {
        if (!enabled || output == null) {
            return output == null ? Map.of() : output;
        }
        List<String> warnings = new ArrayList<>();
        Object sanitized = sanitizeValue(output, "", warnings);
        Map<String, Object> result = sanitized instanceof Map<?, ?> map
                ? new LinkedHashMap<>((Map<String, Object>) map)
                : new LinkedHashMap<>(Map.of("value", sanitized));
        if (!warnings.isEmpty()) {
            result.put("_securityWarnings", warnings.stream().distinct().toList());
        }
        result.put("_sanitized", true);
        return result;
    }

    @SuppressWarnings("unchecked")
    private Object sanitizeValue(Object value, String key, List<String> warnings) {
        if (value == null) {
            return null;
        }
        if (sensitiveKey(key)) {
            warnings.add("redacted_sensitive_key:" + key);
            return "[REDACTED]";
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> sanitized = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String childKey = entry.getKey() == null ? "" : entry.getKey().toString();
                sanitized.put(childKey, sanitizeValue(entry.getValue(), childKey, warnings));
            }
            return sanitized;
        }
        if (value instanceof List<?> list) {
            return list.stream().map(item -> sanitizeValue(item, key, warnings)).toList();
        }
        if (value instanceof String text) {
            return sanitizeText(text, warnings);
        }
        return value;
    }

    private Object sanitizeText(String text, List<String> warnings) {
        String sanitized = EMAIL.matcher(text).replaceAll("[REDACTED_EMAIL]");
        sanitized = PHONE.matcher(sanitized).replaceAll("[REDACTED_PHONE]");
        sanitized = BEARER.matcher(sanitized).replaceAll("Bearer [REDACTED_TOKEN]");
        String risk = promptInjectionGuard.detectRisk(sanitized);
        if (risk != null) {
            warnings.add("prompt_injection_pattern:" + risk);
            sanitized = sanitized.replace(risk, "[REMOVED_INJECTION_PATTERN]");
        }
        if (sanitized.length() > maxStringChars) {
            warnings.add("truncated_long_string");
            sanitized = sanitized.substring(0, maxStringChars) + "...[TRUNCATED]";
        }
        return sanitized;
    }

    private boolean sensitiveKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("-", "_");
        return SENSITIVE_KEYS.contains(normalized);
    }
}
