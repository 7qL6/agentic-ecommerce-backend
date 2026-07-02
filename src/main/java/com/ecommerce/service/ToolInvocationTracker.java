package com.ecommerce.service;

import com.ecommerce.model.Product;
import com.ecommerce.model.ToolInvocationView;
import com.ecommerce.model.UserFeedbackResponse;
import com.ecommerce.model.UserMemoryView;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;

@Component
public class ToolInvocationTracker {

    private final ThreadLocal<List<ToolInvocationView>> toolCalls = ThreadLocal.withInitial(ArrayList::new);
    private final ThreadLocal<Integer> sequence = ThreadLocal.withInitial(() -> 0);

    public void start() {
        toolCalls.set(new ArrayList<>());
        sequence.set(0);
    }

    public void recordSuccess(String toolName, String inputSummary, Object output, double latencyMs) {
        toolCalls.get().add(ToolInvocationView.builder()
                .sequence(nextSequence())
                .toolName(toolName)
                .status("SUCCESS")
                .inputSummary(inputSummary)
                .outputSummary(summarizeOutput(output))
                .latencyMs(latencyMs)
                .build());
    }

    public void recordFailure(String toolName, String inputSummary, RuntimeException exception, double latencyMs) {
        toolCalls.get().add(ToolInvocationView.builder()
                .sequence(nextSequence())
                .toolName(toolName)
                .status("ERROR")
                .inputSummary(inputSummary)
                .outputSummary(null)
                .latencyMs(latencyMs)
                .errorMessage(exception.getMessage())
                .build());
    }

    public List<ToolInvocationView> snapshotAndClear() {
        List<ToolInvocationView> snapshot = List.copyOf(toolCalls.get());
        toolCalls.remove();
        sequence.remove();
        return snapshot;
    }

    private int nextSequence() {
        int next = sequence.get() + 1;
        sequence.set(next);
        return next;
    }

    private String summarizeOutput(Object output) {
        if (output == null) {
            return "null";
        }
        if (output instanceof UserMemoryView memory) {
            return "memory[userId=%s, preferredCategory=%s, priceMin=%s, priceMax=%s, lastIntent=%s]"
                    .formatted(memory.getUserId(), memory.getPreferredCategory(), memory.getPriceMin(), memory.getPriceMax(), memory.getLastIntent());
        }
        if (output instanceof List<?> list) {
            return summarizeList(list);
        }
        if (output instanceof UserFeedbackResponse feedback) {
            return "feedback[userId=%s, productId=%s, feedbackType=%s]"
                    .formatted(feedback.getUserId(), feedback.getProductId(), feedback.getFeedbackType());
        }
        if (output instanceof String text) {
            return abbreviate(text);
        }
        return abbreviate(Objects.toString(output));
    }

    private String summarizeList(List<?> list) {
        if (list.isEmpty()) {
            return "list[count=0]";
        }
        Object first = list.get(0);
        if (first instanceof Product) {
            String ids = list.stream()
                    .filter(Product.class::isInstance)
                    .map(Product.class::cast)
                    .limit(3)
                    .map(Product::getProductId)
                    .collect(Collectors.joining(","));
            return "products[count=%d, ids=%s]".formatted(list.size(), ids);
        }
        if (first instanceof String text) {
            return "knowledge[count=%d, first=%s]".formatted(list.size(), abbreviate(text));
        }
        return "list[count=%d, firstType=%s]".formatted(list.size(), first.getClass().getSimpleName().toLowerCase(Locale.ROOT));
    }

    private String abbreviate(String text) {
        if (text == null || text.length() <= 120) {
            return text;
        }
        return text.substring(0, 117) + "...";
    }
}
