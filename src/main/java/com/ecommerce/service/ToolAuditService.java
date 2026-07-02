package com.ecommerce.service;

import com.ecommerce.common.TraceContext;
import com.ecommerce.entity.ToolAuditRecord;
import com.ecommerce.model.ToolAuditView;
import com.ecommerce.repository.ToolAuditRecordRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.regex.Pattern;

@Service
public class ToolAuditService {

    private static final Logger log = LoggerFactory.getLogger(ToolAuditService.class);
    private static final int MAX_AUDITS = 300;
    private static final String REDACTED = "[REDACTED]";
    private static final Pattern TOKEN_PATTERN = Pattern.compile("(?i)(api[-_ ]?key|token|authorization|password|secret|credential)=([^,}\\s]+)");

    private final ConcurrentLinkedDeque<ToolAuditView> audits = new ConcurrentLinkedDeque<>();
    private final ToolAuditRecordRepository toolAuditRecordRepository;
    private final ObjectMapper objectMapper;
    private final List<String> sensitiveKeys;
    private final int maxOutputSummaryChars;

    public ToolAuditService(
            ToolAuditRecordRepository toolAuditRecordRepository,
            ObjectMapper objectMapper,
            @Value("${app.tool-audit.sensitive-keys:password,pass,secret,token,apiKey,api_key,authorization,credential,accessToken,refreshToken}") String sensitiveKeys,
            @Value("${app.tool-audit.max-output-summary-chars:1200}") int maxOutputSummaryChars) {
        this.toolAuditRecordRepository = toolAuditRecordRepository;
        this.objectMapper = objectMapper;
        this.sensitiveKeys = parseSensitiveKeys(sensitiveKeys);
        this.maxOutputSummaryChars = Math.max(100, maxOutputSummaryChars);
    }

    public void record(String toolName, String provider, String status, String decision, String reason,
                       Map<String, Object> arguments, Object output, double latencyMs) {
        ToolAuditView audit = ToolAuditView.builder()
                .auditId(UUID.randomUUID().toString())
                .traceId(TraceContext.currentTraceId())
                .toolName(toolName)
                .provider(provider)
                .status(status)
                .decision(decision)
                .reason(reason)
                .arguments(redactMap(arguments == null ? Map.of() : arguments))
                .outputSummary(summarizeOutput(output))
                .latencyMs(latencyMs)
                .createdAt(Instant.now())
                .build();
        audits.addFirst(audit);
        try {
            toolAuditRecordRepository.save(toRecord(audit));
        } catch (RuntimeException exception) {
            log.debug("Failed to persist tool audit {}", audit.getAuditId(), exception);
        }
        while (audits.size() > MAX_AUDITS) {
            audits.removeLast();
        }
    }

    public List<ToolAuditView> recent(int limit) {
        int resolvedLimit = limit <= 0 ? 50 : Math.min(limit, 100);
        try {
            List<ToolAuditView> persisted = toolAuditRecordRepository.findTop100ByOrderByCreatedAtDesc().stream()
                    .limit(resolvedLimit)
                    .map(this::toView)
                    .toList();
            if (!persisted.isEmpty()) {
                return persisted;
            }
        } catch (RuntimeException exception) {
            log.debug("Failed to load persisted tool audits; falling back to in-memory buffer", exception);
        }
        return audits.stream()
                .sorted(Comparator.comparing(ToolAuditView::getCreatedAt).reversed())
                .limit(resolvedLimit)
                .toList();
    }

    private ToolAuditRecord toRecord(ToolAuditView audit) {
        ToolAuditRecord record = new ToolAuditRecord();
        record.setAuditId(audit.getAuditId());
        record.setTraceId(audit.getTraceId());
        record.setToolName(audit.getToolName());
        record.setProvider(audit.getProvider());
        record.setStatus(audit.getStatus());
        record.setDecision(audit.getDecision());
        record.setReason(audit.getReason());
        record.setArgumentsJson(writeJson(audit.getArguments() == null ? Map.of() : audit.getArguments()));
        record.setOutputSummary(audit.getOutputSummary());
        record.setLatencyMs(audit.getLatencyMs() == null ? 0.0 : audit.getLatencyMs());
        record.setCreatedAt(audit.getCreatedAt() == null ? Instant.now() : audit.getCreatedAt());
        return record;
    }

    private ToolAuditView toView(ToolAuditRecord record) {
        return ToolAuditView.builder()
                .auditId(record.getAuditId())
                .traceId(record.getTraceId())
                .toolName(record.getToolName())
                .provider(record.getProvider())
                .status(record.getStatus())
                .decision(record.getDecision())
                .reason(record.getReason())
                .arguments(redactMap(readJson(record.getArgumentsJson())))
                .outputSummary(redactText(record.getOutputSummary()))
                .latencyMs(record.getLatencyMs())
                .createdAt(record.getCreatedAt())
                .build();
    }

    private Map<String, Object> redactMap(Map<String, Object> source) {
        Map<String, Object> redacted = new LinkedHashMap<>();
        source.forEach((key, value) -> redacted.put(key, redactValue(key, value)));
        return redacted;
    }

    private Object redactValue(String key, Object value) {
        if (isSensitiveKey(key)) {
            return REDACTED;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> nested = new LinkedHashMap<>();
            map.forEach((nestedKey, nestedValue) -> nested.put(String.valueOf(nestedKey), redactValue(String.valueOf(nestedKey), nestedValue)));
            return nested;
        }
        if (value instanceof Collection<?> collection) {
            return collection.stream().map(item -> redactValue(key, item)).toList();
        }
        if (value instanceof String text) {
            return redactText(text);
        }
        return value;
    }

    private String summarizeOutput(Object output) {
        if (output == null) {
            return null;
        }
        String redacted = redactText(output.toString());
        if (redacted.length() <= maxOutputSummaryChars) {
            return redacted;
        }
        return redacted.substring(0, maxOutputSummaryChars) + "...[truncated]";
    }

    private String redactText(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        return TOKEN_PATTERN.matcher(value).replaceAll("$1=" + REDACTED);
    }

    private boolean isSensitiveKey(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.replace("-", "").replace("_", "").toLowerCase();
        return sensitiveKeys.stream().anyMatch(normalized::contains);
    }

    private List<String> parseSensitiveKeys(String rawKeys) {
        if (rawKeys == null || rawKeys.isBlank()) {
            return List.of();
        }
        return List.of(rawKeys.split(",")).stream()
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .map(value -> value.replace("-", "").replace("_", "").toLowerCase())
                .toList();
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            log.debug("Failed to serialize tool audit payload", exception);
            return "{}";
        }
    }

    private Map<String, Object> readJson(String json) {
        try {
            if (json == null || json.isBlank()) {
                return Map.of();
            }
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (JsonProcessingException exception) {
            log.debug("Failed to deserialize tool audit payload", exception);
            return Map.of();
        }
    }
}