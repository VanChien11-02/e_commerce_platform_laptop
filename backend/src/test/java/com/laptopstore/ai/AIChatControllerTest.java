package com.laptopstore.ai;

import com.laptopstore.ai.controller.AIChatController;
import com.laptopstore.ai.dto.AiChatDtos.AiChatConfigResponse;
import com.laptopstore.ai.dto.AiChatDtos.ChatResponse;
import com.laptopstore.ai.dto.AiChatDtos.NewConversationResponse;
import com.laptopstore.ai.dto.ZaloHandoffDto;
import com.laptopstore.ai.exception.AiErrorCode;
import com.laptopstore.ai.service.AIChatService;
import com.laptopstore.ai.service.ConversationService;
import com.laptopstore.ai.service.ProductRecommendationService;
import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.config.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AIChatController.class)
@Import(SecurityConfig.class)
class AIChatControllerTest {
    @MockitoBean JwtDecoder decoder;
    @MockitoBean SessionValidationApi sessions;
    @MockitoBean AIChatService aiChatService;
    @MockitoBean ProductRecommendationService recommendationService;
    @MockitoBean ConversationService conversationService;

    @Autowired MockMvc mvc;

    @Test
    void configEndpointIsPublicAndNeverExposesApiKey() throws Exception {
        when(aiChatService.getPublicConfig()).thenReturn(new AiChatConfigResponse(
            true,
            true,
            "Laptop AI Assistant",
            "Trợ lý tư vấn laptop thông minh",
            1200,
            AIChatService.QUICK_QUESTIONS,
            new AiChatConfigResponse.ZaloPublicConfig(true, "https://zalo.me/0909123456", "0909123456", "NV TV", "Liên hệ nhân viên tư vấn qua Zalo")
        ));

        mvc.perform(get("/api/ai/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.assistantName").value("Laptop AI Assistant"))
            .andExpect(jsonPath("$.zalo.url").value("https://zalo.me/0909123456"))
            .andExpect(content().string(not(containsString("apiKey"))))
            .andExpect(content().string(not(containsString("GEMINI_API_KEY"))));

        mvc.perform(get("/api/v1/ai/config"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.enabled").value(true));
    }

    @Test
    void chatPostRequiresCsrfAndValidatesEmptyMessage() throws Exception {
        mvc.perform(post("/api/ai/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Xin chào\"}"))
            .andExpect(status().isForbidden());

        mvc.perform(post("/api/ai/chat")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"   \"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void chatPostSucceedsOnBothApiAndApiV1WithCsrf() throws Exception {
        when(aiChatService.chat(any(), anyString())).thenReturn(new ChatResponse(
            "session-1234",
            "Mình gợi ý Dell A15 Gen 13.",
            Instant.parse("2027-01-02T09:00:00Z"),
            "GEMINI",
            List.of(),
            null,
            new ZaloHandoffDto(false, true, null, null, "https://zalo.me/0909123456", "0909123456", "Liên hệ nhân viên tư vấn qua Zalo"),
            List.of("So sánh 2 mẫu laptop"),
            null
        ));

        mvc.perform(post("/api/v1/ai/chat")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Tôi cần laptop lập trình\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sessionId").value("session-1234"))
            .andExpect(jsonPath("$.providerStatus").value("GEMINI"));
    }

    @Test
    void rateLimitReturnsHttp429() throws Exception {
        when(aiChatService.chat(any(), anyString())).thenThrow(new AppException(AiErrorCode.AI_RATE_LIMITED));

        mvc.perform(post("/api/ai/chat")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"spam\"}"))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.code").value("AI_RATE_LIMITED"));
    }

    @Test
    void newAndDeleteConversationEndpointsWork() throws Exception {
        when(aiChatService.startNewConversation(any())).thenReturn(new NewConversationResponse(
            "new-session-99",
            Instant.parse("2027-01-02T09:00:00Z"),
            "Xin chào!",
            AIChatService.QUICK_QUESTIONS
        ));

        mvc.perform(post("/api/ai/conversations/new")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.sessionId").value("new-session-99"));

        mvc.perform(delete("/api/ai/conversations/new-session-99").with(csrf()))
            .andExpect(status().isNoContent());
    }
}
