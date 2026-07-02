package com.ecommerce.common;

import org.slf4j.MDC;

import java.util.Optional;
import java.util.UUID;

public final class TraceContext {

    private TraceContext() {
    }

    public static String currentTraceId() {
        return Optional.ofNullable(MDC.get(RequestTracingFilter.REQUEST_ID_KEY))
                .filter(value -> !value.isBlank())
                .orElseGet(() -> UUID.randomUUID().toString());
    }
}
