package com.laptopstore.ai.service;

import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.dto.AiChatDtos.ConversationHistoryResponse;
import com.laptopstore.ai.dto.AiChatDtos.ConversationHistoryResponse.ConversationMessageDto;
import com.laptopstore.ai.dto.RecommendedProductDto;
import com.laptopstore.ai.provider.AiLanguageModel.ChatTurn;
import com.laptopstore.ai.service.RequirementAnalyzer.AnalyzedRequirements;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Manages bounded, TTL-evicted conversation sessions in memory without storing sensitive PII.
 */
@Service
public class ConversationService {
    private final AiProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, ConversationSession> sessions = new ConcurrentHashMap<>();

    public ConversationService(AiProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public static final class ConversationSession {
        private final String sessionId;
        private final Instant createdAt;
        private volatile Instant lastAccessedAt;
        private final List<ConversationMessageDto> messages = new ArrayList<>();
        private AnalyzedRequirements accumulatedNeeds = AnalyzedRequirements.empty();
        private List<RecommendedProductDto> lastRecommendations = List.of();

        ConversationSession(String sessionId, Instant now) {
            this.sessionId = sessionId;
            this.createdAt = now;
            this.lastAccessedAt = now;
        }

        public String sessionId() {
            return sessionId;
        }

        public Instant createdAt() {
            return createdAt;
        }

        public Instant lastAccessedAt() {
            return lastAccessedAt;
        }

        synchronized void touch(Instant now) {
            this.lastAccessedAt = now;
        }

        public synchronized AnalyzedRequirements accumulatedNeeds() {
            return accumulatedNeeds;
        }

        public synchronized void updateNeeds(AnalyzedRequirements needs) {
            this.accumulatedNeeds = needs;
        }

        public synchronized List<RecommendedProductDto> lastRecommendations() {
            return List.copyOf(lastRecommendations);
        }

        public synchronized void updateRecommendations(List<RecommendedProductDto> recommendations) {
            if (recommendations != null && !recommendations.isEmpty()) {
                this.lastRecommendations = List.copyOf(recommendations);
            }
        }

        public synchronized List<ChatTurn> recentTurnsForModel(int maxTurns) {
            int size = messages.size();
            int start = Math.max(0, size - maxTurns);
            List<ChatTurn> turns = new ArrayList<>(size - start);
            for (int i = start; i < size; i++) {
                ConversationMessageDto msg = messages.get(i);
                turns.add(new ChatTurn(msg.role(), msg.content()));
            }
            return turns;
        }

        public synchronized void appendMessage(String role, String content, Instant timestamp, int maxStored) {
            messages.add(new ConversationMessageDto(UUID.randomUUID().toString(), role, content, timestamp));
            while (messages.size() > maxStored) {
                messages.remove(0);
            }
            this.lastAccessedAt = timestamp;
        }

        public synchronized List<ConversationMessageDto> snapshotMessages() {
            return List.copyOf(messages);
        }
    }

    public ConversationSession createNewSession(String previousSessionId) {
        if (previousSessionId != null && !previousSessionId.isBlank()) {
            sessions.remove(previousSessionId.trim());
        }
        evictIfNeeded();
        Instant now = clock.instant();
        String id = UUID.randomUUID().toString();
        ConversationSession session = new ConversationSession(id, now);
        sessions.put(id, session);
        return session;
    }

    public ConversationSession getOrCreateSession(String requestedSessionId) {
        evictExpired();
        Instant now = clock.instant();
        if (requestedSessionId != null && !requestedSessionId.isBlank()) {
            String trimmed = requestedSessionId.trim();
            ConversationSession existing = sessions.get(trimmed);
            if (existing != null && !isExpired(existing, now)) {
                existing.touch(now);
                return existing;
            }
            if (isSafeSessionId(trimmed)) {
                evictIfNeeded();
                ConversationSession created = new ConversationSession(trimmed, now);
                sessions.put(trimmed, created);
                return created;
            }
        }
        return createNewSession(null);
    }

    public Optional<ConversationSession> findSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        ConversationSession session = sessions.get(sessionId.trim());
        if (session == null || isExpired(session, clock.instant())) {
            sessions.remove(sessionId.trim());
            return Optional.empty();
        }
        session.touch(clock.instant());
        return Optional.of(session);
    }

    public Optional<ConversationHistoryResponse> getHistory(String sessionId) {
        return findSession(sessionId).map(s -> new ConversationHistoryResponse(
            s.sessionId(),
            s.createdAt(),
            s.snapshotMessages()
        ));
    }

    public boolean deleteSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return false;
        }
        return sessions.remove(sessionId.trim()) != null;
    }

    public void appendTurn(ConversationSession session, String userMessage, String assistantMessage) {
        Instant now = clock.instant();
        int maxStored = properties.getChat().getMaxSessionMessages();
        session.appendMessage("user", userMessage, now, maxStored);
        session.appendMessage("assistant", assistantMessage, now, maxStored);
    }

    private boolean isSafeSessionId(String id) {
        return id.length() >= 8 && id.length() <= 64 && id.matches("^[A-Za-z0-9_-]+$");
    }

    private boolean isExpired(ConversationSession session, Instant now) {
        Duration ttl = Duration.ofMinutes(properties.getChat().getSessionTtlMinutes());
        return session.lastAccessedAt().plus(ttl).isBefore(now);
    }

    private void evictExpired() {
        Instant now = clock.instant();
        sessions.entrySet().removeIf(entry -> isExpired(entry.getValue(), now));
    }

    private void evictIfNeeded() {
        evictExpired();
        int maxSessions = properties.getChat().getMaxSessions();
        if (sessions.size() < maxSessions) {
            return;
        }
        sessions.values().stream()
            .sorted(Comparator.comparing(ConversationSession::lastAccessedAt))
            .limit(Math.max(1, sessions.size() - maxSessions + 1))
            .map(ConversationSession::sessionId)
            .forEach(sessions::remove);
    }
}
