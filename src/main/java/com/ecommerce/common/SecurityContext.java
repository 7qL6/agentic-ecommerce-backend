package com.ecommerce.common;

import org.slf4j.MDC;

import java.util.Optional;

public final class SecurityContext {

    public static final String SUBJECT_ID_KEY = "subjectId";
    public static final String ROLE_KEY = "role";
    public static final String TENANT_ID_KEY = "tenantId";

    private SecurityContext() {
    }

    public static String currentSubjectId() {
        return value(SUBJECT_ID_KEY).orElse("");
    }

    public static String currentRole() {
        return value(ROLE_KEY).orElse("");
    }

    public static String currentTenantId() {
        return value(TENANT_ID_KEY).orElse("");
    }

    static void set(String subjectId, String role, String tenantId) {
        put(SUBJECT_ID_KEY, subjectId);
        put(ROLE_KEY, role);
        put(TENANT_ID_KEY, tenantId);
    }

    static void clear() {
        MDC.remove(SUBJECT_ID_KEY);
        MDC.remove(ROLE_KEY);
        MDC.remove(TENANT_ID_KEY);
    }

    private static Optional<String> value(String key) {
        return Optional.ofNullable(MDC.get(key)).filter(value -> !value.isBlank());
    }

    private static void put(String key, String value) {
        if (value != null && !value.isBlank()) {
            MDC.put(key, value);
        }
    }
}
