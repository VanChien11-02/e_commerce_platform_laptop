package com.laptopstore.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class AiChatDtos {
    private AiChatDtos() {}

    public record AiChatConfigResponse(
        boolean enabled,
        boolean aiConfigured,
        String assistantName,
        String assistantSubtitle,
        int maxMessageLength,
        List<String> quickQuestions,
        ZaloPublicConfig zalo
    ) {
        public record ZaloPublicConfig(
            boolean available,
            String url,
            String phone,
            String displayName,
            String buttonLabel
        ) {}
    }

    public record ChatRequest(
        @Size(max = 64, message = "Mã phiên hội thoại không hợp lệ.")
        String sessionId,
        @NotBlank(message = "Nội dung tin nhắn không được để trống.")
        @Size(max = 4000, message = "Tin nhắn quá dài.")
        String message
    ) {}

    public record ChatResponse(
        String sessionId,
        String message,
        Instant timestamp,
        String providerStatus,
        List<RecommendedProductDto> recommendations,
        ProductComparisonDto comparison,
        ZaloHandoffDto handoff,
        List<String> suggestedFollowUps,
        CustomerNeedsSummary extractedNeeds
    ) {}

    public record RecommendationRequest(
        @Size(max = 1000)
        String query,
        @Size(max = 64)
        String useCase,
        Long minBudget,
        Long maxBudget,
        @Size(max = 80)
        String brand,
        Integer minRamGb,
        Integer minSsdGb,
        Boolean dedicatedGpu,
        Integer maxWeightGrams,
        Integer limit
    ) {}

    public record RecommendationResponse(
        String summary,
        CustomerNeedsSummary needs,
        List<RecommendedProductDto> recommendations,
        int totalMatched,
        ZaloHandoffDto handoff
    ) {}

    public record CompareRequest(
        @Size(max = 64)
        String sessionId,
        List<Long> productIds,
        List<Long> variantIds,
        List<String> skus,
        @Size(max = 500)
        String query,
        @Size(max = 64)
        String useCase
    ) {}

    public record CompareResponse(
        String summary,
        ProductComparisonDto comparison,
        List<RecommendedProductDto> products,
        String recommendation,
        ZaloHandoffDto handoff
    ) {}

    public record NewConversationRequest(
        @Size(max = 64)
        String previousSessionId
    ) {}

    public record NewConversationResponse(
        String sessionId,
        Instant createdAt,
        String welcomeMessage,
        List<String> quickQuestions
    ) {}

    public record ConversationHistoryResponse(
        String sessionId,
        Instant createdAt,
        List<ConversationMessageDto> messages
    ) {
        public record ConversationMessageDto(
            String id,
            String role,
            String content,
            Instant timestamp
        ) {}
    }
}
