package com.laptopstore.ai.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.ai")
public class AiProperties {
    private boolean enabled = true;
    private Gemini gemini = new Gemini();
    private Chat chat = new Chat();
    private Zalo zalo = new Zalo();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Gemini getGemini() {
        return gemini;
    }

    public void setGemini(Gemini gemini) {
        this.gemini = gemini;
    }

    public Chat getChat() {
        return chat;
    }

    public void setChat(Chat chat) {
        this.chat = chat;
    }

    public Zalo getZalo() {
        return zalo;
    }

    public void setZalo(Zalo zalo) {
        this.zalo = zalo;
    }

    public static class Gemini {
        private String apiKey = "";
        private String model = "gemini-2.5-flash";
        private String baseUrl = "https://generativelanguage.googleapis.com/v1beta";
        private int timeoutMs = 20000;
        private int maxRetries = 2;
        private long retryBackoffMs = 500;
        private double temperature = 0.4;
        private int maxOutputTokens = 1400;

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey == null ? "" : apiKey.trim();
        }

        public String getModel() {
            return model;
        }

        public void setModel(String model) {
            this.model = (model == null || model.isBlank()) ? "gemini-2.5-flash" : model.trim();
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = (baseUrl == null || baseUrl.isBlank())
                ? "https://generativelanguage.googleapis.com/v1beta"
                : baseUrl.trim().replaceAll("/+$", "");
        }

        public int getTimeoutMs() {
            return timeoutMs;
        }

        public void setTimeoutMs(int timeoutMs) {
            this.timeoutMs = Math.max(1000, Math.min(timeoutMs, 60000));
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = Math.max(0, Math.min(maxRetries, 5));
        }

        public long getRetryBackoffMs() {
            return retryBackoffMs;
        }

        public void setRetryBackoffMs(long retryBackoffMs) {
            this.retryBackoffMs = Math.max(50, Math.min(retryBackoffMs, 5000));
        }

        public double getTemperature() {
            return temperature;
        }

        public void setTemperature(double temperature) {
            this.temperature = Math.max(0.0, Math.min(temperature, 1.0));
        }

        public int getMaxOutputTokens() {
            return maxOutputTokens;
        }

        public void setMaxOutputTokens(int maxOutputTokens) {
            this.maxOutputTokens = Math.max(128, Math.min(maxOutputTokens, 4096));
        }
    }

    public static class Chat {
        private int maxMessageLength = 1200;
        private int maxHistoryMessages = 12;
        private int maxSessionMessages = 40;
        private int sessionTtlMinutes = 120;
        private int maxSessions = 500;
        private int rateLimitPerMinute = 20;
        private int rateLimitPerHour = 120;

        public int getMaxMessageLength() {
            return maxMessageLength;
        }

        public void setMaxMessageLength(int maxMessageLength) {
            this.maxMessageLength = Math.max(100, Math.min(maxMessageLength, 4000));
        }

        public int getMaxHistoryMessages() {
            return maxHistoryMessages;
        }

        public void setMaxHistoryMessages(int maxHistoryMessages) {
            this.maxHistoryMessages = Math.max(2, Math.min(maxHistoryMessages, 30));
        }

        public int getMaxSessionMessages() {
            return maxSessionMessages;
        }

        public void setMaxSessionMessages(int maxSessionMessages) {
            this.maxSessionMessages = Math.max(10, Math.min(maxSessionMessages, 100));
        }

        public int getSessionTtlMinutes() {
            return sessionTtlMinutes;
        }

        public void setSessionTtlMinutes(int sessionTtlMinutes) {
            this.sessionTtlMinutes = Math.max(5, Math.min(sessionTtlMinutes, 1440));
        }

        public int getMaxSessions() {
            return maxSessions;
        }

        public void setMaxSessions(int maxSessions) {
            this.maxSessions = Math.max(20, Math.min(maxSessions, 5000));
        }

        public int getRateLimitPerMinute() {
            return rateLimitPerMinute;
        }

        public void setRateLimitPerMinute(int rateLimitPerMinute) {
            this.rateLimitPerMinute = Math.max(1, Math.min(rateLimitPerMinute, 300));
        }

        public int getRateLimitPerHour() {
            return rateLimitPerHour;
        }

        public void setRateLimitPerHour(int rateLimitPerHour) {
            this.rateLimitPerHour = Math.max(10, Math.min(rateLimitPerHour, 5000));
        }
    }

    public static class Zalo {
        private String supportUrl = "";
        private String supportPhone = "";
        private String displayName = "Nhân viên tư vấn LaptopStore";

        public String getSupportUrl() {
            return supportUrl;
        }

        public void setSupportUrl(String supportUrl) {
            this.supportUrl = supportUrl == null ? "" : supportUrl.trim();
        }

        public String getSupportPhone() {
            return supportPhone;
        }

        public void setSupportPhone(String supportPhone) {
            this.supportPhone = supportPhone == null ? "" : supportPhone.trim();
        }

        public String getDisplayName() {
            return displayName;
        }

        public void setDisplayName(String displayName) {
            this.displayName = (displayName == null || displayName.isBlank())
                ? "Nhân viên tư vấn LaptopStore"
                : displayName.trim();
        }
    }
}
