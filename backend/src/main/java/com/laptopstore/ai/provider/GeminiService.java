package com.laptopstore.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.exception.AiProviderException;
import com.laptopstore.ai.exception.AiProviderException.Reason;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Official Google Gemini REST API client (v1beta generateContent).
 * API key is sent strictly via the x-goog-api-key header and is never logged or exposed.
 */
@Service
public class GeminiService implements AiLanguageModel {
    private static final Logger LOG = LoggerFactory.getLogger(GeminiService.class);
    private static final int MAX_RESPONSE_BYTES = 262_144;

    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    @Autowired
    public GeminiService(AiProperties properties, ObjectMapper objectMapper) {
        this(
            properties,
            objectMapper,
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.min(5000, properties.getGemini().getTimeoutMs())))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()
        );
    }

    public GeminiService(AiProperties properties, ObjectMapper objectMapper, HttpClient httpClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = httpClient;
    }

    @Override
    public boolean isConfigured() {
        String key = properties.getGemini().getApiKey();
        return key != null && !key.isBlank();
    }

    @Override
    public String providerName() {
        return "GEMINI";
    }

    @Override
    public AiGenerationResult generate(AiGenerationRequest request) {
        AiProperties.Gemini cfg = properties.getGemini();
        if (!isConfigured()) {
            throw new AiProviderException(Reason.MISSING_API_KEY, "GEMINI_API_KEY is not configured.", false);
        }

        String payload = serializeRequest(request, cfg);
        URI endpoint = buildEndpoint(cfg);

        int maxAttempts = cfg.getMaxRetries() + 1;
        AiProviderException lastError = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return executeAttempt(endpoint, payload, cfg);
            } catch (AiProviderException ex) {
                lastError = ex;
                if (!ex.isRetryable() || attempt >= maxAttempts) {
                    throw ex;
                }
                long delayMs = cfg.getRetryBackoffMs() * (1L << (attempt - 1));
                LOG.warn("Gemini API attempt {}/{} failed ({}), retrying in {} ms", attempt, maxAttempts, ex.getReason(), delayMs);
                sleepQuietly(delayMs);
            }
        }
        throw lastError != null
            ? lastError
            : new AiProviderException(Reason.UPSTREAM_ERROR, "Gemini request failed.", false);
    }

    private AiGenerationResult executeAttempt(URI endpoint, String payload, AiProperties.Gemini cfg) {
        HttpRequest httpRequest = HttpRequest.newBuilder(endpoint)
            .timeout(Duration.ofMillis(cfg.getTimeoutMs()))
            .header("Content-Type", "application/json; charset=UTF-8")
            .header("Accept", "application/json")
            .header("x-goog-api-key", cfg.getApiKey())
            .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
            .build();

        try {
            HttpResponse<byte[]> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            byte[] body = response.body() == null ? new byte[0] : response.body();

            if (status == 401 || status == 403) {
                LOG.warn("Gemini API rejected credentials with HTTP {}", status);
                throw new AiProviderException(Reason.INVALID_API_KEY, "Invalid Gemini API key or insufficient permissions.", false);
            }
            if (status == 400) {
                String upstreamStatus = extractErrorStatus(body);
                if ("API_KEY_INVALID".equalsIgnoreCase(upstreamStatus) || "INVALID_ARGUMENT".equalsIgnoreCase(upstreamStatus) && containsApiKeyHint(body)) {
                    throw new AiProviderException(Reason.INVALID_API_KEY, "Gemini API key is invalid.", false);
                }
                LOG.warn("Gemini API returned HTTP 400 ({})", upstreamStatus);
                throw new AiProviderException(Reason.UPSTREAM_ERROR, "Gemini rejected request payload.", false);
            }
            if (status == 429) {
                throw new AiProviderException(Reason.RATE_LIMITED, "Gemini API rate limit reached.", true);
            }
            if (status >= 500) {
                throw new AiProviderException(Reason.UPSTREAM_ERROR, "Gemini service returned HTTP " + status, true);
            }
            if (status < 200 || status >= 300) {
                throw new AiProviderException(Reason.UPSTREAM_ERROR, "Unexpected Gemini HTTP status " + status, false);
            }
            if (body.length == 0 || body.length > MAX_RESPONSE_BYTES) {
                throw new AiProviderException(Reason.INVALID_RESPONSE, "Gemini response size out of bounds.", false);
            }

            String text = extractText(body);
            return new AiGenerationResult(text, cfg.getModel(), providerName());
        } catch (AiProviderException ex) {
            throw ex;
        } catch (HttpTimeoutException ex) {
            throw new AiProviderException(Reason.TIMEOUT, "Gemini API request timed out.", true, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AiProviderException(Reason.TIMEOUT, "Gemini API request interrupted.", false, ex);
        } catch (IOException ex) {
            throw new AiProviderException(Reason.UPSTREAM_ERROR, "Network error calling Gemini API.", true, ex);
        }
    }

    private URI buildEndpoint(AiProperties.Gemini cfg) {
        String encodedModel = URLEncoder.encode(cfg.getModel(), StandardCharsets.UTF_8);
        return URI.create(cfg.getBaseUrl() + "/models/" + encodedModel + ":generateContent");
    }

    private String serializeRequest(AiGenerationRequest request, AiProperties.Gemini cfg) {
        try {
            Map<String, Object> root = new LinkedHashMap<>();
            if (request.systemInstruction() != null && !request.systemInstruction().isBlank()) {
                root.put("system_instruction", Map.of(
                    "parts", List.of(Map.of("text", request.systemInstruction()))
                ));
            }

            List<Map<String, Object>> contents = new ArrayList<>();
            if (request.history() != null) {
                for (ChatTurn turn : request.history()) {
                    if (turn == null || turn.text() == null || turn.text().isBlank()) {
                        continue;
                    }
                    String role = "assistant".equalsIgnoreCase(turn.role()) || "model".equalsIgnoreCase(turn.role())
                        ? "model"
                        : "user";
                    contents.add(Map.of(
                        "role", role,
                        "parts", List.of(Map.of("text", turn.text()))
                    ));
                }
            }
            contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", request.userMessage()))
            ));
            root.put("contents", contents);

            Map<String, Object> generationConfig = new LinkedHashMap<>();
            generationConfig.put("temperature", cfg.getTemperature());
            generationConfig.put("maxOutputTokens", cfg.getMaxOutputTokens());
            root.put("generationConfig", generationConfig);

            return objectMapper.writeValueAsString(root);
        } catch (Exception ex) {
            throw new AiProviderException(Reason.UPSTREAM_ERROR, "Failed to build Gemini payload.", false, ex);
        }
    }

    private String extractText(byte[] body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new AiProviderException(Reason.INVALID_RESPONSE, "Gemini returned no candidates.", false);
            }
            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw new AiProviderException(Reason.INVALID_RESPONSE, "Gemini candidate has no content parts.", false);
            }
            StringBuilder sb = new StringBuilder();
            for (JsonNode part : parts) {
                String chunk = part.path("text").asText("");
                if (!chunk.isEmpty()) {
                    if (!sb.isEmpty()) {
                        sb.append('\n');
                    }
                    sb.append(chunk);
                }
            }
            String result = sb.toString().trim();
            if (result.isEmpty()) {
                throw new AiProviderException(Reason.INVALID_RESPONSE, "Gemini returned empty text.", false);
            }
            return result;
        } catch (AiProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AiProviderException(Reason.INVALID_RESPONSE, "Failed to parse Gemini JSON response.", false, ex);
        }
    }

    private String extractErrorStatus(byte[] body) {
        try {
            JsonNode root = objectMapper.readTree(body);
            String reason = root.at("/error/details/0/reason").asText("");
            if (!reason.isBlank()) {
                return reason;
            }
            return root.at("/error/status").asText("UNKNOWN");
        } catch (Exception ignored) {
            return "UNKNOWN";
        }
    }

    private boolean containsApiKeyHint(byte[] body) {
        String text = new String(body, StandardCharsets.UTF_8);
        return text.contains("API_KEY_INVALID") || text.toLowerCase().contains("api key not valid");
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
