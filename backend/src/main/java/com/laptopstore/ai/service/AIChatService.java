package com.laptopstore.ai.service;

import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.dto.AiChatDtos.AiChatConfigResponse;
import com.laptopstore.ai.dto.AiChatDtos.ChatRequest;
import com.laptopstore.ai.dto.AiChatDtos.ChatResponse;
import com.laptopstore.ai.dto.AiChatDtos.CompareRequest;
import com.laptopstore.ai.dto.AiChatDtos.CompareResponse;
import com.laptopstore.ai.dto.AiChatDtos.NewConversationResponse;
import com.laptopstore.ai.dto.ProductComparisonDto;
import com.laptopstore.ai.dto.RecommendedProductDto;
import com.laptopstore.ai.dto.ZaloHandoffDto;
import com.laptopstore.ai.exception.AiErrorCode;
import com.laptopstore.ai.exception.AiProviderException;
import com.laptopstore.ai.provider.AiLanguageModel;
import com.laptopstore.ai.provider.AiLanguageModel.AiGenerationRequest;
import com.laptopstore.ai.provider.AiLanguageModel.AiGenerationResult;
import com.laptopstore.ai.provider.AiLanguageModel.ChatTurn;
import com.laptopstore.ai.service.ConversationService.ConversationSession;
import com.laptopstore.ai.service.ProductRecommendationService.RecommendationOutcome;
import com.laptopstore.ai.service.ProductSearchService.CatalogVariantCandidate;
import com.laptopstore.ai.service.RequirementAnalyzer.AnalyzedRequirements;
import com.laptopstore.ai.service.RequirementAnalyzer.UseCase;
import com.laptopstore.common.exception.AppException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * End-to-end orchestrator for AI laptop consultation chat.
 * Connects conversation memory, real DB product search/ranking, Gemini API, and Zalo handoff.
 */
@Service
public class AIChatService {
    private static final Logger LOG = LoggerFactory.getLogger(AIChatService.class);

    public static final String ASSISTANT_NAME = "Laptop AI Assistant";
    public static final String ASSISTANT_SUBTITLE = "Trợ lý tư vấn laptop thông minh";
    public static final String WELCOME_MESSAGE = """
        Xin chào! Mình là **Laptop AI Assistant** – trợ lý tư vấn chọn laptop của LaptopStore.
        Bạn đang tìm laptop để **lập trình, chơi game, thiết kế đồ họa, học tập hay làm việc văn phòng**? Hãy chia sẻ thêm ngân sách dự kiến để mình gợi ý cấu hình phù hợp nhất từ kho máy hiện tại nhé!
        """;

    public static final List<String> QUICK_QUESTIONS = List.of(
        "Tôi cần laptop để lập trình.",
        "Tôi cần laptop để chơi game.",
        "Tôi cần laptop để thiết kế đồ họa.",
        "Tôi cần laptop văn phòng.",
        "Tôi cần laptop học tập.",
        "Tôi muốn tìm laptop dưới 15 triệu.",
        "Tôi cần laptop pin lâu, nhẹ và dễ mang theo.",
        "Tôi muốn so sánh hai mẫu laptop."
    );

    private final AiProperties properties;
    private final AiLanguageModel languageModel;
    private final RequirementAnalyzer requirementAnalyzer;
    private final ProductSearchService productSearchService;
    private final ProductRecommendationService recommendationService;
    private final ConversationService conversationService;
    private final ZaloSupportService zaloSupportService;
    private final LaptopSalesPromptBuilder promptBuilder;
    private final AiRateLimiter rateLimiter;
    private final Clock clock;

    public AIChatService(
        AiProperties properties,
        AiLanguageModel languageModel,
        RequirementAnalyzer requirementAnalyzer,
        ProductSearchService productSearchService,
        ProductRecommendationService recommendationService,
        ConversationService conversationService,
        ZaloSupportService zaloSupportService,
        LaptopSalesPromptBuilder promptBuilder,
        AiRateLimiter rateLimiter,
        Clock clock
    ) {
        this.properties = properties;
        this.languageModel = languageModel;
        this.requirementAnalyzer = requirementAnalyzer;
        this.productSearchService = productSearchService;
        this.recommendationService = recommendationService;
        this.conversationService = conversationService;
        this.zaloSupportService = zaloSupportService;
        this.promptBuilder = promptBuilder;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    public AiChatConfigResponse getPublicConfig() {
        return new AiChatConfigResponse(
            properties.isEnabled(),
            languageModel.isConfigured(),
            ASSISTANT_NAME,
            ASSISTANT_SUBTITLE,
            properties.getChat().getMaxMessageLength(),
            QUICK_QUESTIONS,
            zaloSupportService.getPublicConfig()
        );
    }

    public NewConversationResponse startNewConversation(String previousSessionId) {
        ConversationSession session = conversationService.createNewSession(previousSessionId);
        return new NewConversationResponse(
            session.sessionId(),
            session.createdAt(),
            WELCOME_MESSAGE.trim(),
            QUICK_QUESTIONS
        );
    }

    public ChatResponse chat(ChatRequest request, String clientKey) {
        if (!properties.isEnabled()) {
            throw new AppException(AiErrorCode.AI_DISABLED);
        }
        String rawMessage = request == null || request.message() == null ? "" : request.message().trim();
        if (rawMessage.isEmpty()) {
            throw new AppException(AiErrorCode.AI_INVALID_REQUEST, java.util.Map.of("message", "Nội dung tin nhắn không được để trống."));
        }
        if (rawMessage.length() > properties.getChat().getMaxMessageLength()) {
            throw new AppException(
                AiErrorCode.AI_MESSAGE_TOO_LONG,
                java.util.Map.of("message", "Tin nhắn tối đa " + properties.getChat().getMaxMessageLength() + " ký tự.")
            );
        }
        if (!rateLimiter.allow(clientKey)) {
            throw new AppException(AiErrorCode.AI_RATE_LIMITED);
        }

        ConversationSession session = conversationService.getOrCreateSession(request.sessionId());
        AnalyzedRequirements currentTurn = requirementAnalyzer.analyze(rawMessage);

        // Prompt injection shield: do not forward injection payloads to Gemini or alter data
        if (currentTurn.promptInjectionDetected()) {
            String refusal = "Mình chỉ hỗ trợ tư vấn chọn mua và so sánh laptop dựa trên dữ liệu chính thức của cửa hàng. "
                + "Giá bán và khuyến mãi được hệ thống quản lý cố định. Bạn cần mình tư vấn dòng laptop nào hôm nay?";
            ZaloHandoffDto handoff = zaloSupportService.evaluate(rawMessage, false, false, false);
            conversationService.appendTurn(session, rawMessage, refusal);
            return new ChatResponse(
                session.sessionId(),
                refusal,
                clock.instant(),
                "GUARDRAIL",
                List.of(),
                null,
                handoff,
                buildFollowUps(session.accumulatedNeeds(), List.of(), null),
                session.accumulatedNeeds().toSummary()
            );
        }

        AnalyzedRequirements mergedNeeds = requirementAnalyzer.merge(session.accumulatedNeeds(), currentTurn);
        session.updateNeeds(mergedNeeds);

        List<RecommendedProductDto> recommendations = List.of();
        ProductComparisonDto comparison = null;
        boolean noMatchingProducts = false;
        boolean onlyOutOfStock = false;

        if (currentTurn.compareIntent()) {
            List<CatalogVariantCandidate> compareCandidates = resolveCompareCandidatesForChat(rawMessage, session);
            if (compareCandidates.size() >= 2) {
                List<RecommendedProductDto> comparedDtos = compareCandidates.stream()
                    .limit(3)
                    .map(c -> recommendationService.toDto(c, 85, List.of("Được chọn để so sánh trực tiếp.")))
                    .toList();
                comparison = recommendationService.buildComparison(comparedDtos, mergedNeeds.useCase());
                recommendations = comparedDtos;
                onlyOutOfStock = comparedDtos.stream().noneMatch(RecommendedProductDto::inStock);
            }
        }

        if (comparison == null && !currentTurn.greetingOnly() && mergedNeeds.hasActionableCriteria()) {
            // Check explicit mentioned products/SKUs first, then requirement-based ranking
            List<CatalogVariantCandidate> mentioned = productSearchService.findMentionedInText(rawMessage, 3);
            if (!mentioned.isEmpty() && currentTurn.useCase() == null && currentTurn.maxBudget() == null) {
                recommendations = mentioned.stream()
                    .map(c -> recommendationService.toDto(c, 90, List.of("Khớp trực tiếp mẫu laptop bạn đang hỏi.")))
                    .toList();
                onlyOutOfStock = recommendations.stream().noneMatch(RecommendedProductDto::inStock);
            } else {
                RecommendationOutcome outcome = recommendationService.recommend(
                    mergedNeeds,
                    ProductRecommendationService.MAX_RECOMMENDATIONS
                );
                recommendations = outcome.recommendations();
                noMatchingProducts = recommendations.isEmpty();
                onlyOutOfStock = outcome.onlyOutOfStockMatched();
            }
        }

        if (!recommendations.isEmpty()) {
            session.updateRecommendations(recommendations);
        }

        ZaloHandoffDto handoff = zaloSupportService.evaluate(rawMessage, noMatchingProducts, onlyOutOfStock, false);

        List<ChatTurn> recentHistory = session.recentTurnsForModel(properties.getChat().getMaxHistoryMessages());
        String systemPrompt = promptBuilder.buildSystemInstruction();
        String groundedPrompt = promptBuilder.buildGroundedUserPrompt(
            rawMessage,
            mergedNeeds,
            recommendations,
            comparison,
            handoff,
            onlyOutOfStock
        );

        String replyText;
        String providerStatus;

        try {
            AiGenerationResult result = languageModel.generate(
                new AiGenerationRequest(systemPrompt, recentHistory, groundedPrompt)
            );
            replyText = result.text();
            providerStatus = result.provider();
        } catch (AiProviderException ex) {
            LOG.warn("AI provider unavailable ({}): falling back to database-grounded response", ex.getReason());
            providerStatus = ex.getReason() == AiProviderException.Reason.MISSING_API_KEY
                ? "FALLBACK_NO_KEY"
                : "FALLBACK_ERROR";
            handoff = zaloSupportService.evaluate(rawMessage, noMatchingProducts, onlyOutOfStock, true);
            replyText = buildFallbackResponse(rawMessage, currentTurn, mergedNeeds, recommendations, comparison, handoff, onlyOutOfStock, ex);
        }

        Instant now = clock.instant();
        conversationService.appendTurn(session, rawMessage, replyText);

        return new ChatResponse(
            session.sessionId(),
            replyText,
            now,
            providerStatus,
            recommendations,
            comparison,
            handoff,
            buildFollowUps(mergedNeeds, recommendations, comparison),
            mergedNeeds.toSummary()
        );
    }

    public CompareResponse compareProducts(CompareRequest request, String clientKey) {
        if (!rateLimiter.allow(clientKey)) {
            throw new AppException(AiErrorCode.AI_RATE_LIMITED);
        }
        List<RecommendedProductDto> sessionFallback = request.sessionId() != null
            ? conversationService.findSession(request.sessionId())
                .map(ConversationSession::lastRecommendations)
                .orElse(List.of())
            : List.of();
        return recommendationService.compare(request, sessionFallback);
    }

    private List<CatalogVariantCandidate> resolveCompareCandidatesForChat(String message, ConversationSession session) {
        List<CatalogVariantCandidate> mentioned = productSearchService.findMentionedInText(message, 3);
        if (mentioned.size() >= 2) {
            return mentioned;
        }
        List<RecommendedProductDto> prev = session.lastRecommendations();
        if (prev.size() >= 2) {
            List<Long> ids = prev.stream().map(RecommendedProductDto::variantId).limit(3).toList();
            return productSearchService.findByVariantIds(ids);
        }
        // If user clicked "Tôi muốn so sánh hai mẫu laptop." right at start, offer 2 popular distinct models from DB
        List<CatalogVariantCandidate> sample = productSearchService.findActiveCatalogSample(10);
        List<CatalogVariantCandidate> distinct = new ArrayList<>();
        for (CatalogVariantCandidate c : sample) {
            boolean sameProduct = distinct.stream().anyMatch(d -> d.productId().equals(c.productId()));
            if (!sameProduct) {
                distinct.add(c);
                if (distinct.size() == 2) {
                    break;
                }
            }
        }
        return distinct;
    }

    private String buildFallbackResponse(
        String rawMessage,
        AnalyzedRequirements currentTurn,
        AnalyzedRequirements mergedNeeds,
        List<RecommendedProductDto> recommendations,
        ProductComparisonDto comparison,
        ZaloHandoffDto handoff,
        boolean onlyOutOfStock,
        AiProviderException cause
    ) {
        StringBuilder sb = new StringBuilder();
        if (currentTurn.greetingOnly()) {
            sb.append(WELCOME_MESSAGE.trim());
            return sb.toString();
        }

        if (comparison != null) {
            sb.append("### ").append(comparison.title()).append("\n\n");
            sb.append(comparison.verdict()).append("\n\n");
            sb.append("Bạn có thể xem chi tiết bảng so sánh thông số thực tế ngay bên dưới.");
        } else if (!recommendations.isEmpty()) {
            if (onlyOutOfStock) {
                sb.append("Mình tìm thấy các mẫu phù hợp trong danh mục nhưng hiện đang **tạm hết hàng** trên kho online:\n\n");
            } else {
                sb.append("Dựa trên nhu cầu bạn chia sẻ");
                if (mergedNeeds.useCase() != null) {
                    sb.append(" (**").append(labelUseCase(mergedNeeds.useCase())).append("**)");
                }
                if (mergedNeeds.maxBudget() != null) {
                    sb.append(" trong tầm **").append(ProductRecommendationService.formatVnd(mergedNeeds.maxBudget())).append("**");
                }
                sb.append(", đây là những mẫu laptop thực tế phù hợp nhất hiện có tại LaptopStore:\n\n");
            }
            for (int i = 0; i < recommendations.size(); i++) {
                RecommendedProductDto p = recommendations.get(i);
                sb.append("**").append(i + 1).append(". ").append(p.name()).append(" (`").append(p.sku()).append("`)**\n");
                sb.append("- CPU: ").append(p.cpu()).append(" · GPU: ").append(p.gpu()).append('\n');
                sb.append("- RAM: ").append(p.ramGb()).append(" GB · SSD: ").append(ProductRecommendationService.formatSsd(p.ssdGb())).append('\n');
                sb.append("- Giá bán: **").append(ProductRecommendationService.formatVnd(p.effectivePrice())).append("**");
                if (p.salePrice() != null) {
                    sb.append(" (giá gốc ").append(ProductRecommendationService.formatVnd(p.listPrice())).append(')');
                }
                sb.append(" · ").append(p.inStock() ? "Còn " + p.availableQty() + " máy" : "Tạm hết hàng").append('\n');
                if (!p.matchReasons().isEmpty()) {
                    sb.append("- Lý do đề xuất: ").append(p.matchReasons().get(0)).append('\n');
                }
                sb.append('\n');
            }
            if (recommendations.size() >= 2) {
                sb.append("Bạn có muốn mình **so sánh chi tiết hai mẫu laptop** này không?");
            }
        } else if (mergedNeeds.useCase() != null && mergedNeeds.maxBudget() == null) {
            sb.append("Để mình chọn đúng cấu hình **").append(labelUseCase(mergedNeeds.useCase()))
                .append("** phù hợp nhất, bạn dự kiến ngân sách khoảng bao nhiêu và thường dùng những phần mềm nào?");
        } else {
            sb.append("Hiện trợ lý AI đang tạm gián đoạn kết nối mô hình ngôn ngữ");
            if (cause.getReason() == AiProviderException.Reason.TIMEOUT) {
                sb.append(" do hết thời gian phản hồi");
            }
            sb.append(". Bạn có thể thử mô tả rõ hơn nhu cầu và ngân sách (ví dụ: *laptop lập trình 20 triệu*) hoặc liên hệ nhân viên tư vấn qua Zalo bên dưới nhé!");
        }

        if (handoff != null && handoff.recommended() && handoff.message() != null) {
            sb.append("\n\n> ").append(handoff.message());
        }
        return sb.toString().trim();
    }

    private List<String> buildFollowUps(
        AnalyzedRequirements needs,
        List<RecommendedProductDto> recommendations,
        ProductComparisonDto comparison
    ) {
        List<String> followUps = new ArrayList<>();
        if (recommendations.size() >= 2 && comparison == null) {
            followUps.add("So sánh 2 mẫu laptop đầu tiên giúp mình.");
        }
        if (needs.maxBudget() == null) {
            followUps.add("Ngân sách của mình khoảng 20 triệu.");
        }
        if (needs.useCase() == null) {
            followUps.add("Mình dùng chủ yếu cho lập trình và văn phòng.");
        }
        if (followUps.size() < 3) {
            followUps.add("Tư vấn thêm mẫu mỏng nhẹ, pin lâu.");
        }
        if (followUps.size() < 3) {
            followUps.add("Mình muốn liên hệ nhân viên tư vấn qua Zalo.");
        }
        return followUps.stream().distinct().limit(3).toList();
    }

    private String labelUseCase(UseCase useCase) {
        return switch (useCase) {
            case PROGRAMMING -> "Lập trình";
            case GAMING -> "Chơi game";
            case GRAPHIC_DESIGN -> "Thiết kế đồ họa";
            case OFFICE -> "Văn phòng";
            case STUDENT -> "Học tập / Sinh viên";
            case PORTABLE -> "Mỏng nhẹ & Pin lâu";
            case GENERAL -> "Đa dụng";
        };
    }
}
