package com.laptopstore.ai.dto;

public record ZaloHandoffDto(
    boolean recommended,
    boolean available,
    String reason,
    String message,
    String zaloUrl,
    String zaloPhone,
    String buttonLabel
) {}
