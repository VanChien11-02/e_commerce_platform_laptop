package com.laptopstore.ai.controller;

import com.laptopstore.ai.dto.AiChatDtos.AiChatConfigResponse;
import com.laptopstore.ai.dto.AiChatDtos.ChatRequest;
import com.laptopstore.ai.dto.AiChatDtos.ChatResponse;
import com.laptopstore.ai.dto.AiChatDtos.CompareRequest;
import com.laptopstore.ai.dto.AiChatDtos.CompareResponse;
import com.laptopstore.ai.dto.AiChatDtos.ConversationHistoryResponse;
import com.laptopstore.ai.dto.AiChatDtos.NewConversationRequest;
import com.laptopstore.ai.dto.AiChatDtos.NewConversationResponse;
import com.laptopstore.ai.dto.AiChatDtos.RecommendationRequest;
import com.laptopstore.ai.dto.AiChatDtos.RecommendationResponse;
import com.laptopstore.ai.exception.AiErrorCode;
import com.laptopstore.ai.service.AIChatService;
import com.laptopstore.ai.service.ConversationService;
import com.laptopstore.ai.service.ProductRecommendationService;
import com.laptopstore.common.exception.AppException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints for the AI Laptop Sales Assistant.
 * Mapped under both /api/ai and /api/v1/ai for specification compliance and SPA api-v1 consistency.
 */
@RestController
@RequestMapping({"/api/ai", "/api/v1/ai"})
@Tag(name = "AI Assistant", description = "Trợ lý tư vấn bán laptop bằng Google Gemini API")
public class AIChatController {
    private final AIChatService aiChatService;
    private final ProductRecommendationService recommendationService;
    private final ConversationService conversationService;

    public AIChatController(
        AIChatService aiChatService,
        ProductRecommendationService recommendationService,
        ConversationService conversationService
    ) {
        this.aiChatService = aiChatService;
        this.recommendationService = recommendationService;
        this.conversationService = conversationService;
    }

    @GetMapping("/config")
    @Operation(summary = "Lấy cấu hình công khai của AI Chatbox (không bao gồm API key)")
    public AiChatConfigResponse getConfig() {
        return aiChatService.getPublicConfig();
    }

    @PostMapping("/chat")
    @Operation(summary = "Gửi tin nhắn tư vấn laptop và nhận phản hồi AI kèm sản phẩm thực từ database")
    public ChatResponse chat(@Valid @RequestBody ChatRequest request, HttpServletRequest httpRequest) {
        return aiChatService.chat(request, resolveClientKey(httpRequest, request.sessionId()));
    }

    @PostMapping("/recommendations")
    @Operation(summary = "Tìm và xếp hạng tối đa 3 mẫu laptop phù hợp nhu cầu từ database")
    public RecommendationResponse recommend(@Valid @RequestBody RecommendationRequest request) {
        return recommendationService.recommendFromRequest(request);
    }

    @PostMapping("/compare")
    @Operation(summary = "So sánh chi tiết 2–3 mẫu laptop theo thông số thực tế từ database")
    public CompareResponse compare(@Valid @RequestBody CompareRequest request, HttpServletRequest httpRequest) {
        return aiChatService.compareProducts(request, resolveClientKey(httpRequest, request.sessionId()));
    }

    @PostMapping("/conversations/new")
    @Operation(summary = "Tạo phiên hội thoại AI mới")
    public NewConversationResponse createConversation(@Valid @RequestBody(required = false) NewConversationRequest request) {
        String previous = request == null ? null : request.previousSessionId();
        return aiChatService.startNewConversation(previous);
    }

    @GetMapping("/conversations/{sessionId}")
    @Operation(summary = "Lấy lịch sử hội thoại của phiên chat")
    public ConversationHistoryResponse getConversation(@PathVariable String sessionId) {
        return conversationService.getHistory(sessionId)
            .orElseThrow(() -> new AppException(AiErrorCode.AI_CONVERSATION_NOT_FOUND));
    }

    @DeleteMapping("/conversations/{sessionId}")
    @Operation(summary = "Xóa lịch sử phiên hội thoại")
    public ResponseEntity<Void> clearConversation(@PathVariable String sessionId) {
        conversationService.deleteSession(sessionId);
        return ResponseEntity.noContent().build();
    }

    private String resolveClientKey(HttpServletRequest request, String sessionId) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String ip = (forwarded != null && !forwarded.isBlank())
            ? forwarded.split(",")[0].trim()
            : request.getRemoteAddr();
        if (ip != null && !ip.isBlank()) {
            return ip;
        }
        return (sessionId != null && !sessionId.isBlank()) ? "session:" + sessionId : "anonymous";
    }
}
