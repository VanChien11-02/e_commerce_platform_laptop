package com.laptopstore.ai.dto;

import java.util.List;

public record ProductComparisonDto(
    String title,
    List<RecommendedProductDto> products,
    List<ComparisonRow> rows,
    String verdict
) {
    public record ComparisonRow(
        String criterion,
        List<String> values,
        Integer winnerIndex
    ) {}
}
