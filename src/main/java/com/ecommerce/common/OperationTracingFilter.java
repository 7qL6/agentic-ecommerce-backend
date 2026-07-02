package com.ecommerce.common;

import com.ecommerce.service.OperationTraceService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 40)
public class OperationTracingFilter extends OncePerRequestFilter {

    private final OperationTraceService operationTraceService;

    public OperationTracingFilter(OperationTraceService operationTraceService) {
        this.operationTraceService = operationTraceService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (!request.getRequestURI().startsWith("/api/")) {
            filterChain.doFilter(request, response);
            return;
        }
        OperationTraceService.SpanScope span = operationTraceService.start("http.request", "http", Map.of(
                "method", request.getMethod(),
                "path", request.getRequestURI()
        ));
        try {
            filterChain.doFilter(request, response);
            if (span != null) {
                span.success();
            }
        } catch (ServletException | IOException exception) {
            if (span != null) {
                span.error(exception);
            }
            throw exception;
        } catch (RuntimeException exception) {
            if (span != null) {
                span.error(exception);
            }
            throw exception;
        }
    }
}
