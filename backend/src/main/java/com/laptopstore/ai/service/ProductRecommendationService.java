package com.laptopstore.ai.service;

import com.laptopstore.ai.dto.AiChatDtos.CompareRequest;
import com.laptopstore.ai.dto.AiChatDtos.CompareResponse;
import com.laptopstore.ai.dto.AiChatDtos.RecommendationRequest;
import com.laptopstore.ai.dto.AiChatDtos.RecommendationResponse;
import com.laptopstore.ai.dto.ProductComparisonDto;
import com.laptopstore.ai.dto.ProductComparisonDto.ComparisonRow;
import com.laptopstore.ai.dto.RecommendedProductDto;
import com.laptopstore.ai.dto.ZaloHandoffDto;
import com.laptopstore.ai.exception.AiErrorCode;
import com.laptopstore.ai.service.ProductSearchService.CatalogVariantCandidate;
import com.laptopstore.ai.service.ProductSearchService.SearchCriteria;
import com.laptopstore.ai.service.RequirementAnalyzer.AnalyzedRequirements;
import com.laptopstore.ai.service.RequirementAnalyzer.UseCase;
import com.laptopstore.common.exception.AppException;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Ranks real database laptop variants against customer needs, returns up to 3 best matches,
 * and builds structured side-by-side comparisons.
 */
@Service
public class ProductRecommendationService {
    public static final int MAX_RECOMMENDATIONS = 3;

    private final ProductSearchService searchService;
    private final RequirementAnalyzer analyzer;
    private final ZaloSupportService zaloSupportService;

    public ProductRecommendationService(
        ProductSearchService searchService,
        RequirementAnalyzer analyzer,
        ZaloSupportService zaloSupportService
    ) {
        this.searchService = searchService;
        this.analyzer = analyzer;
        this.zaloSupportService = zaloSupportService;
    }

    public record RecommendationOutcome(
        List<RecommendedProductDto> recommendations,
        int totalMatched,
        boolean onlyOutOfStockMatched
    ) {}

    public RecommendationResponse recommendFromRequest(RecommendationRequest request) {
        AnalyzedRequirements analyzed = request.query() != null && !request.query().isBlank()
            ? analyzer.analyze(request.query())
            : AnalyzedRequirements.empty();

        UseCase explicitUseCase = parseUseCase(request.useCase());
        UseCase useCase = explicitUseCase != null ? explicitUseCase : analyzed.useCase();
        Long minBudget = request.minBudget() != null ? request.minBudget() : analyzed.minBudget();
        Long maxBudget = request.maxBudget() != null ? request.maxBudget() : analyzed.maxBudget();
        String brand = (request.brand() != null && !request.brand().isBlank())
            ? request.brand().trim()
            : analyzed.preferredBrand();
        Integer minRam = request.minRamGb() != null ? request.minRamGb() : analyzed.minRamGb();
        Integer minSsd = request.minSsdGb() != null ? request.minSsdGb() : analyzed.minSsdGb();
        Boolean dedicatedGpu = request.dedicatedGpu() != null ? request.dedicatedGpu() : analyzed.dedicatedGpu();
        Integer maxWeight = request.maxWeightGrams() != null ? request.maxWeightGrams() : analyzed.maxWeightGrams();

        AnalyzedRequirements combined = new AnalyzedRequirements(
            useCase,
            minBudget,
            maxBudget,
            brand,
            minRam,
            minSsd,
            dedicatedGpu,
            maxWeight != null ? true : analyzed.lightweightPreferred(),
            maxWeight,
            analyzed.mentionedSoftware(),
            analyzed.searchKeywords(),
            false,
            false,
            false
        );

        int limit = request.limit() == null
            ? MAX_RECOMMENDATIONS
            : Math.max(1, Math.min(request.limit(), MAX_RECOMMENDATIONS));

        RecommendationOutcome outcome = recommend(combined, limit);
        boolean needHandoff = outcome.recommendations().isEmpty() || outcome.onlyOutOfStockMatched();
        ZaloHandoffDto handoff = zaloSupportService.evaluate(
            request.query(),
            outcome.recommendations().isEmpty(),
            outcome.onlyOutOfStockMatched(),
            false
        );

        String summary = buildRecommendationSummary(combined, outcome, needHandoff);
        return new RecommendationResponse(
            summary,
            combined.toSummary(),
            outcome.recommendations(),
            outcome.totalMatched(),
            handoff
        );
    }

    public RecommendationOutcome recommend(AnalyzedRequirements req, int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, MAX_RECOMMENDATIONS));

        // 1. Strict search with in-stock products first
        List<CatalogVariantCandidate> candidates = searchService.searchCandidates(new SearchCriteria(
            req.minBudget(),
            req.maxBudget(),
            req.preferredBrand(),
            req.minRamGb(),
            req.minSsdGb(),
            req.dedicatedGpu(),
            req.maxWeightGrams(),
            List.of(),
            false,
            18
        ));

        boolean onlyOutOfStock = false;

        // 2. If nothing in stock matched strictly, check if matching products exist out of stock
        if (candidates.isEmpty()) {
            List<CatalogVariantCandidate> outOfStockMatches = searchService.searchCandidates(new SearchCriteria(
                req.minBudget(),
                req.maxBudget(),
                req.preferredBrand(),
                req.minRamGb(),
                req.minSsdGb(),
                req.dedicatedGpu(),
                req.maxWeightGrams(),
                List.of(),
                true,
                18
            ));
            if (!outOfStockMatches.isEmpty()) {
                candidates = outOfStockMatches;
                onlyOutOfStock = candidates.stream().noneMatch(CatalogVariantCandidate::isInStock);
            }
        }

        // 3. Relax secondary constraints (keep budget/brand if set) while clearly scoring real fit
        if (candidates.isEmpty() && (req.maxBudget() != null || req.preferredBrand() != null)) {
            candidates = searchService.searchCandidates(new SearchCriteria(
                null,
                req.maxBudget() != null ? Math.round(req.maxBudget() * 1.15) : null,
                req.preferredBrand(),
                null,
                null,
                null,
                null,
                List.of(),
                true,
                18
            ));
            if (!candidates.isEmpty()) {
                onlyOutOfStock = candidates.stream().noneMatch(CatalogVariantCandidate::isInStock);
            }
        }

        // 4. Fallback to general catalog sample if still empty (unless strict unavailable brand requested)
        if (candidates.isEmpty() && req.preferredBrand() == null) {
            candidates = searchService.findActiveCatalogSample(12);
            if (!candidates.isEmpty()) {
                onlyOutOfStock = candidates.stream().noneMatch(CatalogVariantCandidate::isInStock);
            }
        }

        if (candidates.isEmpty()) {
            return new RecommendationOutcome(List.of(), 0, false);
        }

        List<ScoredCandidate> scored = candidates.stream()
            .map(c -> scoreCandidate(c, req))
            .sorted(Comparator
                .comparing(ScoredCandidate::inStock).reversed()
                .thenComparingInt(ScoredCandidate::score).reversed()
                .thenComparingLong(sc -> sc.candidate().effectivePrice()))
            .toList();

        // Deduplicate by productId first so customer sees diverse laptop models
        Map<Long, ScoredCandidate> bestByProduct = new LinkedHashMap<>();
        for (ScoredCandidate sc : scored) {
            bestByProduct.putIfAbsent(sc.candidate().productId(), sc);
        }

        List<ScoredCandidate> chosen = new ArrayList<>(bestByProduct.values().stream().limit(limit).toList());
        // If only 1 product matched (e.g., narrow brand/budget), include a 2nd variant of that product if helpful
        if (chosen.size() < 2 && scored.size() >= 2) {
            for (ScoredCandidate sc : scored) {
                boolean alreadyPicked = chosen.stream()
                    .anyMatch(existing -> existing.candidate().variantId().equals(sc.candidate().variantId()));
                if (!alreadyPicked) {
                    chosen.add(sc);
                    if (chosen.size() >= limit) {
                        break;
                    }
                }
            }
        }

        List<RecommendedProductDto> dtos = chosen.stream()
            .map(sc -> toDto(sc.candidate(), sc.score(), sc.reasons()))
            .toList();

        boolean finalOnlyOutOfStock = onlyOutOfStock || (!dtos.isEmpty() && dtos.stream().noneMatch(RecommendedProductDto::inStock));
        return new RecommendationOutcome(dtos, bestByProduct.size(), finalOnlyOutOfStock);
    }

    public CompareResponse compare(CompareRequest request, List<RecommendedProductDto> sessionFallback) {
        List<CatalogVariantCandidate> resolved = resolveComparisonCandidates(request, sessionFallback);
        if (resolved.size() < 2) {
            throw new AppException(AiErrorCode.AI_COMPARE_INSUFFICIENT_PRODUCTS);
        }

        UseCase useCase = parseUseCase(request.useCase());
        if (useCase == null && request.query() != null && !request.query().isBlank()) {
            useCase = analyzer.analyze(request.query()).useCase();
        }
        AnalyzedRequirements req = new AnalyzedRequirements(
            useCase, null, null, null, null, null, null, null, null, List.of(), List.of(), true, false, false
        );

        List<RecommendedProductDto> products = resolved.stream()
            .limit(3)
            .map(c -> {
                ScoredCandidate sc = scoreCandidate(c, req);
                return toDto(c, sc.score(), sc.reasons());
            })
            .toList();

        ProductComparisonDto comparison = buildComparison(products, useCase);
        ZaloHandoffDto handoff = zaloSupportService.evaluate(
            request.query(),
            false,
            products.stream().anyMatch(p -> !p.inStock()),
            false
        );

        return new CompareResponse(
            comparison.title(),
            comparison,
            products,
            comparison.verdict(),
            handoff
        );
    }

    public ProductComparisonDto buildComparison(List<RecommendedProductDto> products, UseCase useCase) {
        List<RecommendedProductDto> compared = products.stream().limit(3).toList();
        String title = "So sánh " + String.join(" vs ", compared.stream().map(p -> p.name() + " (" + p.sku() + ")").toList());

        List<ComparisonRow> rows = new ArrayList<>();
        rows.add(new ComparisonRow("Thương hiệu", compared.stream().map(RecommendedProductDto::brandName).toList(), null));
        rows.add(new ComparisonRow("Mã cấu hình (SKU)", compared.stream().map(RecommendedProductDto::sku).toList(), null));
        rows.add(new ComparisonRow("CPU", compared.stream().map(RecommendedProductDto::cpu).toList(), bestCpuIndex(compared)));
        rows.add(new ComparisonRow("GPU", compared.stream().map(RecommendedProductDto::gpu).toList(), bestGpuIndex(compared)));
        rows.add(new ComparisonRow("RAM", compared.stream().map(p -> p.ramGb() + " GB").toList(), bestIntMaxIndex(compared.stream().map(RecommendedProductDto::ramGb).toList())));
        rows.add(new ComparisonRow("Ổ cứng SSD", compared.stream().map(p -> formatSsd(p.ssdGb())).toList(), bestIntMaxIndex(compared.stream().map(RecommendedProductDto::ssdGb).toList())));
        rows.add(new ComparisonRow("Màn hình", compared.stream().map(p -> p.screen() != null ? p.screen() : "Chưa cập nhật").toList(), null));
        rows.add(new ComparisonRow("Trọng lượng", compared.stream().map(p -> formatWeight(p.weightGrams())).toList(), bestIntMinIndex(compared.stream().map(RecommendedProductDto::weightGrams).toList())));
        rows.add(new ComparisonRow("Bảo hành", compared.stream().map(p -> p.warrantyMonths() + " tháng").toList(), bestIntMaxIndex(compared.stream().map(RecommendedProductDto::warrantyMonths).toList())));
        rows.add(new ComparisonRow("Giá niêm yết", compared.stream().map(p -> formatVnd(p.listPrice())).toList(), null));
        rows.add(new ComparisonRow("Giá bán hiện tại", compared.stream().map(p -> p.salePrice() != null ? formatVnd(p.effectivePrice()) + " (KM)" : formatVnd(p.effectivePrice())).toList(), bestLongMinIndex(compared.stream().map(RecommendedProductDto::effectivePrice).toList())));
        rows.add(new ComparisonRow("Tình trạng kho", compared.stream().map(p -> p.inStock() ? "Còn " + p.availableQty() + " máy" : "Tạm hết hàng").toList(), null));

        String verdict = buildComparisonVerdict(compared, useCase);
        return new ProductComparisonDto(title, compared, rows, verdict);
    }

    public List<CatalogVariantCandidate> resolveComparisonCandidates(CompareRequest request, List<RecommendedProductDto> sessionFallback) {
        Map<Long, CatalogVariantCandidate> uniqueByVariant = new LinkedHashMap<>();

        if (request.variantIds() != null && !request.variantIds().isEmpty()) {
            for (CatalogVariantCandidate c : searchService.findByVariantIds(request.variantIds())) {
                uniqueByVariant.putIfAbsent(c.variantId(), c);
            }
        }
        if (request.skus() != null && !request.skus().isEmpty()) {
            for (CatalogVariantCandidate c : searchService.findBySkus(request.skus())) {
                uniqueByVariant.putIfAbsent(c.variantId(), c);
            }
        }
        if (request.productIds() != null && !request.productIds().isEmpty()) {
            Map<Long, CatalogVariantCandidate> byProduct = new LinkedHashMap<>();
            for (CatalogVariantCandidate c : searchService.findByProductIds(request.productIds())) {
                byProduct.putIfAbsent(c.productId(), c);
            }
            for (CatalogVariantCandidate c : byProduct.values()) {
                uniqueByVariant.putIfAbsent(c.variantId(), c);
            }
        }
        if (uniqueByVariant.size() < 2 && request.query() != null && !request.query().isBlank()) {
            for (CatalogVariantCandidate c : searchService.findMentionedInText(request.query(), 3)) {
                uniqueByVariant.putIfAbsent(c.variantId(), c);
            }
        }
        if (uniqueByVariant.size() < 2 && sessionFallback != null && !sessionFallback.isEmpty()) {
            List<Long> fallbackVariantIds = sessionFallback.stream()
                .map(RecommendedProductDto::variantId)
                .limit(3)
                .toList();
            for (CatalogVariantCandidate c : searchService.findByVariantIds(fallbackVariantIds)) {
                uniqueByVariant.putIfAbsent(c.variantId(), c);
            }
        }
        return new ArrayList<>(uniqueByVariant.values());
    }

    public RecommendedProductDto toDto(CatalogVariantCandidate c, int score, List<String> reasons) {
        long discountAmount = (c.salePrice() != null && c.salePrice() < c.listPrice())
            ? c.listPrice() - c.salePrice()
            : 0L;
        int discountPercent = (discountAmount > 0 && c.listPrice() > 0)
            ? (int) Math.round((discountAmount * 100.0) / c.listPrice())
            : 0;

        return new RecommendedProductDto(
            c.productId(),
            c.variantId(),
            c.slug(),
            c.sku(),
            c.productName(),
            c.brandName(),
            c.categories(),
            c.cpuLabel(),
            c.gpuLabel(),
            c.gpuType(),
            c.ramGb(),
            c.ssdGb(),
            c.screen(),
            c.weightGrams(),
            c.color(),
            c.warrantyMonths(),
            c.listPrice(),
            c.salePrice(),
            c.effectivePrice(),
            discountAmount,
            discountPercent,
            c.availableQty(),
            c.isInStock(),
            c.isActive(),
            c.description(),
            c.imageUrl(),
            c.productUrl(),
            Math.max(0, Math.min(score, 100)),
            reasons
        );
    }

    private record ScoredCandidate(CatalogVariantCandidate candidate, int score, List<String> reasons) {
        boolean inStock() {
            return candidate.isInStock();
        }
    }

    private ScoredCandidate scoreCandidate(CatalogVariantCandidate c, AnalyzedRequirements req) {
        int score = 45;
        List<String> reasons = new ArrayList<>();
        String cpuLower = c.cpuLabel().toLowerCase(Locale.ROOT);
        String screenLower = c.screen() == null ? "" : c.screen().toLowerCase(Locale.ROOT);
        boolean dedicated = "DEDICATED".equalsIgnoreCase(c.gpuType());

        if (c.isInStock()) {
            score += 10;
        } else {
            score -= 20;
            reasons.add("Hiện tạm hết hàng trong kho, có thể liên hệ Zalo để kiểm tra lịch nhập.");
        }

        // Budget scoring
        if (req.maxBudget() != null) {
            if (c.effectivePrice() <= req.maxBudget()) {
                score += 15;
                reasons.add("Giá " + formatVnd(c.effectivePrice()) + " phù hợp ngân sách dự kiến.");
            } else {
                score -= 12;
            }
        }
        if (req.minBudget() != null && c.effectivePrice() >= req.minBudget()) {
            score += 5;
        }

        // Brand preference
        if (req.preferredBrand() != null && c.brandName().equalsIgnoreCase(req.preferredBrand())) {
            score += 10;
            reasons.add("Đúng thương hiệu " + c.brandName() + " bạn quan tâm.");
        }

        // Use case scoring
        UseCase useCase = req.useCase();
        if (useCase == UseCase.PROGRAMMING) {
            if (c.ramGb() >= 32) {
                score += 18;
                reasons.add("RAM 32 GB chạy mượt IDE, Docker và máy ảo song song.");
            } else if (c.ramGb() >= 16) {
                score += 13;
                reasons.add("RAM 16 GB đáp ứng tốt lập trình, IDE và Docker cơ bản.");
            }
            if (cpuLower.contains("13700h") || cpuLower.contains("13420h") || cpuLower.contains("7840u") || cpuLower.contains("ultra")) {
                score += 12;
                reasons.add("CPU " + c.cpuLabel() + " đa nhân mạnh mẽ cho biên dịch code.");
            }
            if (c.ssdGb() >= 512) {
                score += 6;
            }
        } else if (useCase == UseCase.GAMING) {
            if (dedicated) {
                score += 24;
                if (c.gpuLabel().toLowerCase(Locale.ROOT).contains("4060")) {
                    score += 6;
                }
                reasons.add("Trang bị GPU rời " + c.gpuLabel() + " đáp ứng tốt nhu cầu chơi game.");
            } else {
                score -= 15;
            }
            if (screenLower.contains("165hz") || screenLower.contains("120hz")) {
                score += 10;
                reasons.add("Màn hình tần số quét cao (" + c.screen() + ") mượt khi chơi game.");
            }
            if (c.ramGb() >= 16) {
                score += 8;
            }
        } else if (useCase == UseCase.GRAPHIC_DESIGN) {
            if (dedicated) {
                score += 18;
                reasons.add("GPU rời " + c.gpuLabel() + " hỗ trợ tăng tốc dựng hình và biên tập video.");
            }
            if (screenLower.contains("oled") || screenLower.contains("qhd") || screenLower.contains("2.8k") || screenLower.contains("2.5k")) {
                score += 15;
                reasons.add("Màn hình độ phân giải cao (" + c.screen() + ") sắc nét cho thiết kế.");
            }
            if (c.ramGb() >= 16) {
                score += 10;
            }
        } else if (useCase == UseCase.PORTABLE || Boolean.TRUE.equals(req.lightweightPreferred())) {
            if (c.weightGrams() != null && c.weightGrams() <= 1450) {
                score += 20;
                reasons.add("Trọng lượng nhẹ chỉ " + formatWeight(c.weightGrams()) + ", rất dễ mang theo.");
            } else if (c.weightGrams() != null && c.weightGrams() <= 1650) {
                score += 10;
                reasons.add("Thiết kế gọn nhẹ " + formatWeight(c.weightGrams()) + ".");
            }
            if (cpuLower.contains("7840u") || cpuLower.contains("7530u") || cpuLower.contains("ultra")) {
                score += 10;
                reasons.add("CPU " + c.cpuLabel() + " tối ưu tiết kiệm điện và thời lượng pin.");
            }
        } else if (useCase == UseCase.OFFICE || useCase == UseCase.STUDENT) {
            if (c.weightGrams() != null && c.weightGrams() <= 1600) {
                score += 12;
                reasons.add("Gọn nhẹ " + formatWeight(c.weightGrams()) + ", thuận tiện di chuyển hàng ngày.");
            }
            if (c.ramGb() >= 16) {
                score += 10;
                reasons.add("RAM " + c.ramGb() + " GB đa nhiệm mượt nhiều tab trình duyệt và ứng dụng học tập/văn phòng.");
            } else {
                score += 4;
            }
            if (c.effectivePrice() <= 17_500_000L) {
                score += 10;
            }
        }

        if (c.salePrice() != null && c.salePrice() < c.listPrice()) {
            score += 5;
            reasons.add("Đang có giá khuyến mãi " + formatVnd(c.salePrice()) + " (giá niêm yết " + formatVnd(c.listPrice()) + ").");
        }

        if (reasons.isEmpty()) {
            reasons.add("Cấu hình cân đối: " + c.cpuLabel() + ", RAM " + c.ramGb() + " GB, SSD " + formatSsd(c.ssdGb()) + ".");
        }

        return new ScoredCandidate(c, score, reasons.stream().distinct().limit(3).toList());
    }

    private String buildComparisonVerdict(List<RecommendedProductDto> products, UseCase useCase) {
        if (products.size() < 2) {
            return "Cần ít nhất 2 sản phẩm để đưa ra nhận định so sánh.";
        }
        RecommendedProductDto bestOverall = products.get(0);
        RecommendedProductDto cheapest = products.stream()
            .min(Comparator.comparingLong(RecommendedProductDto::effectivePrice))
            .orElse(bestOverall);
        RecommendedProductDto strongestGpu = products.stream()
            .max(Comparator.comparingInt(p -> gpuRank(p.gpu(), p.gpuType())))
            .orElse(bestOverall);
        RecommendedProductDto lightest = products.stream()
            .filter(p -> p.weightGrams() != null)
            .min(Comparator.comparingInt(RecommendedProductDto::weightGrams))
            .orElse(bestOverall);

        if (useCase == UseCase.GAMING || useCase == UseCase.GRAPHIC_DESIGN) {
            return "Với nhu cầu đồ họa/chơi game, **" + strongestGpu.name() + " (" + strongestGpu.sku() + ")** nổi bật hơn nhờ GPU "
                + strongestGpu.gpu() + ". Nếu bạn muốn tối ưu ngân sách hơn, hãy cân nhắc **" + cheapest.name() + " (" + cheapest.sku() + ")** ("
                + formatVnd(cheapest.effectivePrice()) + ").";
        }
        if (useCase == UseCase.PORTABLE || useCase == UseCase.OFFICE || useCase == UseCase.STUDENT) {
            return "Nếu ưu tiên di chuyển gọn nhẹ, **" + lightest.name() + " (" + lightest.sku() + ")** (" + formatWeight(lightest.weightGrams())
                + ") là lựa chọn rất hợp lý. Nếu cần tối ưu chi phí, **" + cheapest.name() + " (" + cheapest.sku() + ")** có giá tốt nhất ("
                + formatVnd(cheapest.effectivePrice()) + ").";
        }
        return "Chọn **" + strongestGpu.name() + " (" + strongestGpu.sku() + ")** nếu ưu tiên hiệu năng/đồ họa cao nhất; chọn **"
            + lightest.name() + " (" + lightest.sku() + ")** nếu ưu tiên gọn nhẹ (" + formatWeight(lightest.weightGrams())
            + "); hoặc chọn **" + cheapest.name() + " (" + cheapest.sku() + ")** để tối ưu chi phí (" + formatVnd(cheapest.effectivePrice()) + ").";
    }

    private String buildRecommendationSummary(AnalyzedRequirements req, RecommendationOutcome outcome, boolean needHandoff) {
        if (outcome.recommendations().isEmpty()) {
            return "Hiện chưa tìm thấy mẫu laptop khớp chính xác trong kho dữ liệu theo tiêu chí bạn đưa ra. Bạn có thể nới rộng tiêu chí hoặc liên hệ nhân viên tư vấn qua Zalo.";
        }
        if (outcome.onlyOutOfStockMatched()) {
            return "Tìm thấy " + outcome.recommendations().size()
                + " mẫu phù hợp trong danh mục nhưng hiện đang tạm hết hàng trong kho. Bạn có thể liên hệ Zalo để kiểm tra lịch nhập hàng.";
        }
        return "Tìm thấy " + outcome.recommendations().size() + " lựa chọn phù hợp nhất từ kho sản phẩm hiện tại.";
    }

    private Integer bestCpuIndex(List<RecommendedProductDto> list) {
        int bestIdx = -1;
        int bestRank = -1;
        for (int i = 0; i < list.size(); i++) {
            int rank = cpuRank(list.get(i).cpu());
            if (rank > bestRank) {
                bestRank = rank;
                bestIdx = i;
            }
        }
        int finalRank = bestRank;
        long ties = list.stream().filter(p -> cpuRank(p.cpu()) == finalRank).count();
        return ties == 1 ? bestIdx : null;
    }

    private Integer bestGpuIndex(List<RecommendedProductDto> list) {
        int bestIdx = -1;
        int bestRank = -1;
        for (int i = 0; i < list.size(); i++) {
            int rank = gpuRank(list.get(i).gpu(), list.get(i).gpuType());
            if (rank > bestRank) {
                bestRank = rank;
                bestIdx = i;
            }
        }
        int finalRank = bestRank;
        long ties = list.stream().filter(p -> gpuRank(p.gpu(), p.gpuType()) == finalRank).count();
        return ties == 1 ? bestIdx : null;
    }

    private int cpuRank(String cpu) {
        String s = cpu == null ? "" : cpu.toLowerCase(Locale.ROOT);
        if (s.contains("13700h") || s.contains("i7")) return 90;
        if (s.contains("ryzen 7") || s.contains("7840u")) return 85;
        if (s.contains("ultra 5") || s.contains("125h")) return 82;
        if (s.contains("13420h") || s.contains("i5")) return 75;
        if (s.contains("ryzen 5") || s.contains("7530u")) return 70;
        return 50;
    }

    private int gpuRank(String gpu, String gpuType) {
        String s = gpu == null ? "" : gpu.toLowerCase(Locale.ROOT);
        if (s.contains("4060")) return 95;
        if (s.contains("4050")) return 85;
        if ("DEDICATED".equalsIgnoreCase(gpuType)) return 80;
        if (s.contains("780m")) return 55;
        return 40;
    }

    private Integer bestIntMaxIndex(List<Integer> values) {
        int bestIdx = -1;
        int best = Integer.MIN_VALUE;
        for (int i = 0; i < values.size(); i++) {
            Integer v = values.get(i);
            if (v != null && v > best) {
                best = v;
                bestIdx = i;
            }
        }
        if (bestIdx < 0) return null;
        int finalBest = best;
        long ties = values.stream().filter(v -> v != null && v == finalBest).count();
        return ties == 1 ? bestIdx : null;
    }

    private Integer bestIntMinIndex(List<Integer> values) {
        int bestIdx = -1;
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < values.size(); i++) {
            Integer v = values.get(i);
            if (v != null && v < best) {
                best = v;
                bestIdx = i;
            }
        }
        if (bestIdx < 0) return null;
        int finalBest = best;
        long ties = values.stream().filter(v -> v != null && v == finalBest).count();
        return ties == 1 ? bestIdx : null;
    }

    private Integer bestLongMinIndex(List<Long> values) {
        int bestIdx = -1;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < values.size(); i++) {
            Long v = values.get(i);
            if (v != null && v < best) {
                best = v;
                bestIdx = i;
            }
        }
        if (bestIdx < 0) return null;
        long finalBest = best;
        long ties = values.stream().filter(v -> v != null && v == finalBest).count();
        return ties == 1 ? bestIdx : null;
    }

    private UseCase parseUseCase(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UseCase.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return analyzer.analyze(raw).useCase();
        }
    }

    public static String formatVnd(Long amount) {
        if (amount == null) {
            return "Liên hệ";
        }
        NumberFormat nf = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN"));
        return nf.format(amount) + " đ";
    }

    public static String formatSsd(Integer ssdGb) {
        if (ssdGb == null) {
            return "Chưa rõ";
        }
        if (ssdGb >= 1024 && ssdGb % 1024 == 0) {
            return (ssdGb / 1024) + " TB SSD";
        }
        return ssdGb + " GB SSD";
    }

    public static String formatWeight(Integer grams) {
        if (grams == null || grams <= 0) {
            return "Chưa cập nhật";
        }
        return String.format(Locale.forLanguageTag("vi-VN"), "%.2f kg", grams / 1000.0);
    }
}
