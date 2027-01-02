package com.laptopstore.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.exception.AiProviderException;
import com.laptopstore.ai.exception.AiProviderException.Reason;
import com.laptopstore.ai.provider.AiLanguageModel.AiGenerationRequest;
import com.laptopstore.ai.provider.AiLanguageModel.AiGenerationResult;
import com.laptopstore.ai.provider.AiLanguageModel.ChatTurn;
import com.laptopstore.ai.provider.GeminiService;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GeminiServiceTest {
    private HttpServer server;
    private ExecutorService serverExecutor;
    private String baseUrl;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        serverExecutor = Executors.newCachedThreadPool();
        server.setExecutor(serverExecutor);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
    }

    private AiProperties propertiesWithKey(String apiKey) {
        AiProperties props = new AiProperties();
        props.getGemini().setApiKey(apiKey);
        props.getGemini().setModel("gemini-2.5-flash");
        props.getGemini().setBaseUrl(baseUrl);
        props.getGemini().setTimeoutMs(1500);
        props.getGemini().setMaxRetries(2);
        props.getGemini().setRetryBackoffMs(50);
        return props;
    }

    @Test
    void sendsApiKeyInHeaderAndParsesGeminiResponseWithHistory() {
        AtomicReference<String> receivedKey = new AtomicReference<>();
        AtomicReference<String> receivedPath = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();

        server.createContext("/models/gemini-2.5-flash:generateContent", exchange -> {
            receivedKey.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            receivedPath.set(exchange.getRequestURI().toString());
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          { "text": "Mình gợi ý mẫu Dell A15 Gen 13 phù hợp lập trình." }
                        ]
                      }
                    }
                  ]
                }
                """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });

        GeminiService service = new GeminiService(propertiesWithKey("test-secret-key"), objectMapper);
        AiGenerationResult result = service.generate(new AiGenerationRequest(
            "You are Laptop AI Assistant.",
            List.of(new ChatTurn("user", "Tôi cần laptop lập trình"), new ChatTurn("assistant", "Ngân sách bao nhiêu?")),
            "Khoảng 20 triệu"
        ));

        assertThat(result.provider()).isEqualTo("GEMINI");
        assertThat(result.model()).isEqualTo("gemini-2.5-flash");
        assertThat(result.text()).contains("Dell A15 Gen 13");
        assertThat(receivedKey.get()).isEqualTo("test-secret-key");
        assertThat(receivedPath.get()).doesNotContain("test-secret-key");
        assertThat(receivedBody.get()).contains("system_instruction");
        assertThat(receivedBody.get()).contains("\"role\":\"model\"");
        assertThat(receivedBody.get()).contains("Khoảng 20 triệu");
    }

    @Test
    void rejectsMissingApiKeyWithoutNetworkCall() {
        GeminiService service = new GeminiService(propertiesWithKey(""), objectMapper);
        assertThat(service.isConfigured()).isFalse();
        assertThatThrownBy(() -> service.generate(new AiGenerationRequest("sys", List.of(), "hi")))
            .isInstanceOf(AiProviderException.class)
            .extracting(ex -> ((AiProviderException) ex).getReason())
            .isEqualTo(Reason.MISSING_API_KEY);
    }

    @Test
    void handlesInvalidApiKeyWithoutRetrying() {
        AtomicInteger attempts = new AtomicInteger();
        server.createContext("/models/gemini-2.5-flash:generateContent", exchange -> {
            attempts.incrementAndGet();
            byte[] resp = """
                {
                  "error": {
                    "code": 400,
                    "message": "API key not valid. Please pass a valid API key.",
                    "status": "INVALID_ARGUMENT",
                    "details": [{ "reason": "API_KEY_INVALID" }]
                  }
                }
                """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(400, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });

        GeminiService service = new GeminiService(propertiesWithKey("bad-key"), objectMapper);
        assertThatThrownBy(() -> service.generate(new AiGenerationRequest("sys", List.of(), "hello")))
            .isInstanceOf(AiProviderException.class)
            .extracting(ex -> ((AiProviderException) ex).getReason())
            .isEqualTo(Reason.INVALID_API_KEY);
        assertThat(attempts.get()).isEqualTo(1);
    }

    @Test
    void retriesOnTransientServerErrorAndSucceeds() {
        AtomicInteger attempts = new AtomicInteger();
        server.createContext("/models/gemini-2.5-flash:generateContent", exchange -> {
            int current = attempts.incrementAndGet();
            if (current == 1) {
                byte[] err = "{\"error\":{\"status\":\"UNAVAILABLE\"}}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(503, err.length);
                exchange.getResponseBody().write(err);
                exchange.close();
                return;
            }
            byte[] ok = """
                {"candidates":[{"content":{"parts":[{"text":"Phản hồi sau khi retry thành công."}]}}]}
                """.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, ok.length);
            exchange.getResponseBody().write(ok);
            exchange.close();
        });

        GeminiService service = new GeminiService(propertiesWithKey("valid-key"), objectMapper);
        AiGenerationResult result = service.generate(new AiGenerationRequest("sys", List.of(), "hello"));
        assertThat(attempts.get()).isEqualTo(2);
        assertThat(result.text()).contains("retry thành công");
    }

    @Test
    void handlesTimeoutGracefully() {
        AtomicInteger attempts = new AtomicInteger();
        server.createContext("/models/gemini-2.5-flash:generateContent", exchange -> {
            attempts.incrementAndGet();
            try {
                Thread.sleep(2500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            exchange.close();
        });

        AiProperties props = propertiesWithKey("valid-key");
        props.getGemini().setTimeoutMs(1000);
        props.getGemini().setMaxRetries(1);

        GeminiService service = new GeminiService(props, objectMapper);
        assertThatThrownBy(() -> service.generate(new AiGenerationRequest("sys", List.of(), "hello")))
            .isInstanceOf(AiProviderException.class)
            .extracting(ex -> ((AiProviderException) ex).getReason())
            .isEqualTo(Reason.TIMEOUT);
        assertThat(attempts.get()).isEqualTo(2);
    }
}
