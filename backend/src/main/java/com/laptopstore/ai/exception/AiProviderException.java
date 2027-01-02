package com.laptopstore.ai.exception;

public class AiProviderException extends RuntimeException {
    public enum Reason {
        MISSING_API_KEY,
        INVALID_API_KEY,
        RATE_LIMITED,
        TIMEOUT,
        UPSTREAM_ERROR,
        INVALID_RESPONSE
    }

    private final Reason reason;
    private final boolean retryable;

    public AiProviderException(Reason reason, String message, boolean retryable) {
        super(message);
        this.reason = reason;
        this.retryable = retryable;
    }

    public AiProviderException(Reason reason, String message, boolean retryable, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.retryable = retryable;
    }

    public Reason getReason() {
        return reason;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
