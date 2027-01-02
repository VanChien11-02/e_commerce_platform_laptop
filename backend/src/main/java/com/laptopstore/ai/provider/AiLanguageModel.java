package com.laptopstore.ai.provider;

import java.util.List;

/**
 * Provider abstraction allowing Gemini to be replaced by another AI engine in the future.
 */
public interface AiLanguageModel {
    AiGenerationResult generate(AiGenerationRequest request);

    boolean isConfigured();

    String providerName();

    record ChatTurn(String role, String text) {}

    record AiGenerationRequest(
        String systemInstruction,
        List<ChatTurn> history,
        String userMessage
    ) {}

    record AiGenerationResult(
        String text,
        String model,
        String provider
    ) {}
}
