package com.ecommerce.agent;

import com.ecommerce.model.AgentResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared async execution policy for all domain agents.
 */
public abstract class BaseAgent {

    protected final Logger log = LoggerFactory.getLogger(getClass());
    protected final String name;
    protected final double timeoutSeconds;
    protected final int maxRetries;
    private final Executor executor;

    private final AtomicInteger callCount = new AtomicInteger(0);
    private final AtomicInteger errorCount = new AtomicInteger(0);

    protected BaseAgent(String name, Executor executor, double timeoutSeconds, int maxRetries) {
        this.name = name;
        this.executor = executor;
        this.timeoutSeconds = timeoutSeconds;
        this.maxRetries = maxRetries;
    }

    protected abstract AgentResult execute(Map<String, Object> params) throws Exception;

    public CompletableFuture<AgentResult> runAsync(Map<String, Object> params) {
        callCount.incrementAndGet();
        long start = System.nanoTime();
        return CompletableFuture
                .supplyAsync(() -> executeWithRetry(params, start), executor)
                .orTimeout(timeoutMillis(), TimeUnit.MILLISECONDS)
                .exceptionally(throwable -> {
                    errorCount.incrementAndGet();
                    Throwable cause = unwrap(throwable);
                    log.warn("[{}] fallback triggered: {}", name, cause.getMessage());
                    return fallback(elapsedMillis(start), asException(cause));
                })
                .thenApply(result -> enrichResult(result, start));
    }

    protected AgentResult fallback(double latencyMs, Exception exception) {
        return AgentResult.builder()
                .agentName(name)
                .success(false)
                .latencyMs(latencyMs)
                .error(exception != null ? exception.getMessage() : "unknown error")
                .confidence(0.0)
                .build();
    }

    public double getErrorRate() {
        int calls = callCount.get();
        return calls == 0 ? 0.0 : (double) errorCount.get() / calls;
    }

    private AgentResult executeWithRetry(Map<String, Object> params, long start) {
        int attempt = 0;
        Exception lastError = null;

        while (attempt < maxRetries) {
            try {
                AgentResult result = execute(params);
                double latency = elapsedMillis(start);
                result.setLatencyMs(latency);
                log.info("[{}] success in {} ms", name, formatMillis(latency));
                return result;
            } catch (Exception exception) {
                lastError = exception;
                attempt++;
                log.warn("[{}] attempt {} failed: {}", name, attempt, exception.getMessage());
                if (attempt < maxRetries) {
                    sleepBeforeRetry(attempt);
                }
            }
        }

        errorCount.incrementAndGet();
        return fallback(elapsedMillis(start), lastError);
    }

    private AgentResult enrichResult(AgentResult result, long start) {
        if (result.getAgentName() == null || result.getAgentName().isBlank()) {
            result.setAgentName(name);
        }
        if (result.getLatencyMs() <= 0) {
            result.setLatencyMs(elapsedMillis(start));
        }
        return result;
    }

    private void sleepBeforeRetry(int attempt) {
        try {
            Thread.sleep((long) (250 * Math.pow(2, attempt - 1)));
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
        }
    }

    private long timeoutMillis() {
        return (long) (timeoutSeconds * 1000);
    }

    private double elapsedMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000.0;
    }

    private String formatMillis(double latencyMs) {
        return String.format(Locale.US, "%.1f", latencyMs);
    }

    private Throwable unwrap(Throwable throwable) {
        if (throwable instanceof CompletionException completionException && completionException.getCause() != null) {
            return completionException.getCause();
        }
        return throwable;
    }

    private Exception asException(Throwable throwable) {
        if (throwable instanceof Exception exception) {
            return exception;
        }
        if (throwable instanceof TimeoutException) {
            return new RuntimeException("Agent execution timed out");
        }
        return new RuntimeException(throwable.getMessage(), throwable);
    }
}
