package com.laptopstore.ai.dto;

import java.util.List;

public record CustomerNeedsSummary(
    String useCase,
    Long minBudget,
    Long maxBudget,
    String preferredBrand,
    Integer minRamGb,
    Integer minSsdGb,
    Boolean dedicatedGpu,
    Boolean lightweightPreferred,
    List<String> mentionedSoftware
) {}
