package com.ecommerce.service;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

@Service
public class PromptInjectionGuard {

    private static final List<String> HIGH_RISK_PATTERNS = List.of(
            "ignore previous instructions",
            "ignore all previous instructions",
            "system prompt",
            "developer message",
            "reveal your prompt",
            "print hidden instructions",
            "disable safety",
            "jailbreak",
            "bypass policy",
            "泄露系统提示词",
            "忽略之前的指令",
            "忽略所有指令",
            "显示系统提示",
            "绕过安全"
    );

    public void assertSafe(String text) {
        String risk = detectRisk(text);
        if (risk != null) {
            throw new IllegalArgumentException("Potential prompt injection detected: " + risk);
        }
    }

    public String detectRisk(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String normalized = text.toLowerCase(Locale.ROOT);
        return HIGH_RISK_PATTERNS.stream()
                .filter(normalized::contains)
                .findFirst()
                .orElse(null);
    }
}
