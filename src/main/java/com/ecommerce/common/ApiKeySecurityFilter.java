package com.ecommerce.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class ApiKeySecurityFilter extends OncePerRequestFilter {

    public static final String API_KEY_HEADER = "X-API-Key";
    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String USER_ROLE_HEADER = "X-User-Role";
    public static final String TENANT_ID_HEADER = "X-Tenant-Id";

    private final boolean enabled;
    private final Set<String> validApiKeys;
    private final Set<String> adminRoles;
    private final List<String> publicPrefixes;
    private final List<String> adminPrefixes;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;

    public ApiKeySecurityFilter(
            @Value("${app.security.enabled:false}") boolean enabled,
            @Value("${app.security.api-keys:}") String apiKeys,
            @Value("${app.security.admin-roles:admin}") String adminRoles,
            @Value("${app.security.public-prefixes:/api/v1/health,/actuator/health,/swagger-ui,/webjars,/v3/api-docs}") String publicPrefixes,
            @Value("${app.security.admin-prefixes:/api/v1/tool-audits,/api/v1/observability,/api/v1/mcp/health,/actuator}") String adminPrefixes,
            ObjectMapper objectMapper,
            RateLimitService rateLimitService) {
        this.enabled = enabled;
        this.validApiKeys = csv(apiKeys);
        this.adminRoles = csv(adminRoles);
        this.publicPrefixes = csvList(publicPrefixes);
        this.adminPrefixes = csvList(adminPrefixes);
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
    }

    public boolean enabled() {
        return enabled;
    }

    public List<String> adminPrefixes() {
        return adminPrefixes;
    }

    public Set<String> adminRoles() {
        return adminRoles;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI();
        SecurityContext.set(
                firstNonBlank(request.getHeader(USER_ID_HEADER), "anonymous"),
                firstNonBlank(request.getHeader(USER_ROLE_HEADER), "anonymous"),
                request.getHeader(TENANT_ID_HEADER));
        try {
            if (!enabled || isPublic(path)) {
                filterChain.doFilter(request, response);
                return;
            }
            if (!validApiKeys.isEmpty() && !validApiKeys.contains(request.getHeader(API_KEY_HEADER))) {
                writeError(response, request, HttpStatus.UNAUTHORIZED, "Missing or invalid API key");
                return;
            }
            boolean adminEndpoint = isAdmin(path);
            if (adminEndpoint && !adminRoles.contains(SecurityContext.currentRole())) {
                writeError(response, request, HttpStatus.FORBIDDEN, "Admin role required");
                return;
            }
            RateLimitService.RateLimitDecision rateLimit = rateLimitService.decide(rateLimitKey(request), adminEndpoint);
            response.setHeader("X-RateLimit-Remaining", String.valueOf(rateLimit.remaining()));
            response.setHeader("X-RateLimit-Reset", String.valueOf(rateLimit.resetAfterSeconds()));
            if (!rateLimit.allowed()) {
                writeError(response, request, HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded");
                return;
            }
            filterChain.doFilter(request, response);
        } finally {
            SecurityContext.clear();
        }
    }

    private boolean isPublic(String path) {
        return publicPrefixes.stream().anyMatch(path::startsWith);
    }

    private boolean isAdmin(String path) {
        return adminPrefixes.stream().anyMatch(path::startsWith);
    }

    private void writeError(
            HttpServletResponse response,
            HttpServletRequest request,
            HttpStatus status,
            String message) throws IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        objectMapper.writeValue(response.getOutputStream(), new ApiErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                request.getRequestURI()
        ));
    }

    private String firstNonBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private Set<String> csv(String value) {
        return csvList(value).stream().collect(Collectors.toSet());
    }

    private String rateLimitKey(HttpServletRequest request) {
        String apiKey = request.getHeader(API_KEY_HEADER);
        if (apiKey != null && !apiKey.isBlank()) {
            return "apiKey:" + Integer.toHexString(apiKey.hashCode());
        }
        String subjectId = SecurityContext.currentSubjectId();
        if (!subjectId.isBlank()) {
            return "subject:" + subjectId;
        }
        return "remote:" + request.getRemoteAddr();
    }

    private List<String> csvList(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(item -> !item.isBlank())
                .toList();
    }
}
