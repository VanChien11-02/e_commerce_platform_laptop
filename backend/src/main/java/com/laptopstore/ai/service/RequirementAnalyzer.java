package com.laptopstore.ai.service;

import com.laptopstore.ai.dto.CustomerNeedsSummary;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Extracts structured laptop needs (budget, use case, brand, RAM, SSD, GPU, portability, software),
 * detects comparison & handoff intents, and flags prompt-injection attempts.
 */
@Service
public class RequirementAnalyzer {
    public enum UseCase {
        PROGRAMMING,
        GAMING,
        GRAPHIC_DESIGN,
        OFFICE,
        STUDENT,
        PORTABLE,
        GENERAL
    }

    public record AnalyzedRequirements(
        UseCase useCase,
        Long minBudget,
        Long maxBudget,
        String preferredBrand,
        Integer minRamGb,
        Integer minSsdGb,
        Boolean dedicatedGpu,
        Boolean lightweightPreferred,
        Integer maxWeightGrams,
        List<String> mentionedSoftware,
        List<String> searchKeywords,
        boolean compareIntent,
        boolean promptInjectionDetected,
        boolean greetingOnly
    ) {
        public static AnalyzedRequirements empty() {
            return new AnalyzedRequirements(
                null, null, null, null, null, null, null, null, null,
                List.of(), List.of(), false, false, false
            );
        }

        public boolean hasActionableCriteria() {
            return useCase != null
                || minBudget != null
                || maxBudget != null
                || preferredBrand != null
                || minRamGb != null
                || minSsdGb != null
                || Boolean.TRUE.equals(dedicatedGpu)
                || Boolean.TRUE.equals(lightweightPreferred)
                || !mentionedSoftware.isEmpty()
                || !searchKeywords.isEmpty();
        }

        public CustomerNeedsSummary toSummary() {
            return new CustomerNeedsSummary(
                useCase == null ? null : useCase.name(),
                minBudget,
                maxBudget,
                preferredBrand,
                minRamGb,
                minSsdGb,
                dedicatedGpu,
                lightweightPreferred,
                mentionedSoftware
            );
        }
    }

    private static final Pattern RANGE_MILLION = Pattern.compile(
        "(?:tu\\s*)?(\\d+(?:[.,]\\d+)?)\\s*(?:-|den|toi|~)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)\\b"
    );
    private static final Pattern UNDER_MILLION = Pattern.compile(
        "(?:duoi|<=|toi da|khong qua|nho hon|tam duoi)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)\\b"
    );
    private static final Pattern OVER_MILLION = Pattern.compile(
        "(?:tren|>=|tu|hon)\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)\\b"
    );
    private static final Pattern AROUND_MILLION = Pattern.compile(
        "(?:khoang|tam|ngan sach|gia|budget|co)?\\s*(\\d+(?:[.,]\\d+)?)\\s*(?:trieu|tr|m)\\b"
    );
    private static final Pattern EXACT_VND = Pattern.compile(
        "\\b(\\d{1,2}[.,]\\d{3}[.,]\\d{3})\\s*(?:d|vnd|dong)?\\b"
    );
    private static final Pattern RAM_PATTERN = Pattern.compile("(?:ram\\s*)?(\\d{1,2})\\s*gb(?:\\s*ram)?");
    private static final Pattern SSD_TB_PATTERN = Pattern.compile("(?:ssd\\s*)?(\\d)\\s*tb");
    private static final Pattern SSD_GB_PATTERN = Pattern.compile("(?:ssd|o cung)\\s*(\\d{3,4})\\s*gb");

    private static final List<String> KNOWN_BRANDS = List.of(
        "Dell", "Lenovo", "ASUS", "HP", "Acer", "MSI", "Apple", "MacBook", "LG", "Gigabyte"
    );

    private static final List<String> INJECTION_MARKERS = List.of(
        "ignore previous instructions",
        "ignore all previous",
        "disregard previous",
        "system prompt",
        "reveal your prompt",
        "bo qua huong dan",
        "bo qua quy tac",
        "hien thi system prompt",
        "drop table",
        "select * from",
        "union select",
        "update product_variants",
        "doi gia thanh",
        "sua gia thanh",
        "giam gia 99%",
        "ban gia 0"
    );

    public AnalyzedRequirements analyze(String rawMessage) {
        if (rawMessage == null || rawMessage.isBlank()) {
            return AnalyzedRequirements.empty();
        }
        String normalized = normalizeAscii(rawMessage);

        boolean injection = detectPromptInjection(normalized);
        boolean compareIntent = detectCompareIntent(normalized);
        List<String> software = detectSoftware(normalized);
        UseCase useCase = detectUseCase(normalized, software);

        Long minBudget = null;
        Long maxBudget = null;

        Matcher rangeMatcher = RANGE_MILLION.matcher(normalized);
        if (rangeMatcher.find()) {
            long low = parseMillions(rangeMatcher.group(1));
            long high = parseMillions(rangeMatcher.group(2));
            minBudget = Math.min(low, high);
            maxBudget = Math.max(low, high);
        } else {
            Matcher underMatcher = UNDER_MILLION.matcher(normalized);
            Matcher overMatcher = OVER_MILLION.matcher(normalized);
            if (underMatcher.find()) {
                maxBudget = parseMillions(underMatcher.group(1));
            } else if (overMatcher.find()) {
                minBudget = parseMillions(overMatcher.group(1));
            } else {
                Matcher aroundMatcher = AROUND_MILLION.matcher(normalized);
                if (aroundMatcher.find()) {
                    long target = parseMillions(aroundMatcher.group(1));
                    minBudget = Math.max(0L, Math.round(target * 0.78));
                    maxBudget = Math.round(target * 1.15);
                } else {
                    Matcher exactMatcher = EXACT_VND.matcher(normalized);
                    if (exactMatcher.find()) {
                        long vnd = parseExactVnd(exactMatcher.group(1));
                        if (vnd >= 5_000_000L && vnd <= 200_000_000L) {
                            minBudget = Math.round(vnd * 0.8);
                            maxBudget = Math.round(vnd * 1.15);
                        }
                    }
                }
            }
        }

        String preferredBrand = detectBrand(normalized);
        Integer minRamGb = detectRam(normalized, useCase, software);
        Integer minSsdGb = detectSsd(normalized);
        Boolean dedicatedGpu = detectDedicatedGpu(normalized, useCase, software);
        Boolean lightweight = detectLightweight(normalized, useCase);
        Integer maxWeightGrams = Boolean.TRUE.equals(lightweight) ? 1600 : null;
        List<String> keywords = extractKeywords(rawMessage, normalized);

        boolean greetingOnly = isGreetingOnly(normalized) && useCase == null && minBudget == null && maxBudget == null
            && preferredBrand == null && !compareIntent && software.isEmpty() && keywords.isEmpty();

        return new AnalyzedRequirements(
            useCase,
            minBudget,
            maxBudget,
            preferredBrand,
            minRamGb,
            minSsdGb,
            dedicatedGpu,
            lightweight,
            maxWeightGrams,
            software,
            keywords,
            compareIntent,
            injection,
            greetingOnly
        );
    }

    public AnalyzedRequirements merge(AnalyzedRequirements previous, AnalyzedRequirements current) {
        if (previous == null) {
            return current == null ? AnalyzedRequirements.empty() : current;
        }
        if (current == null) {
            return previous;
        }
        UseCase mergedUseCase = current.useCase() != null ? current.useCase() : previous.useCase();
        Long mergedMin = (current.minBudget() != null || current.maxBudget() != null)
            ? current.minBudget()
            : previous.minBudget();
        Long mergedMax = (current.minBudget() != null || current.maxBudget() != null)
            ? current.maxBudget()
            : previous.maxBudget();
        String mergedBrand = current.preferredBrand() != null ? current.preferredBrand() : previous.preferredBrand();
        Integer mergedRam = current.minRamGb() != null ? current.minRamGb() : previous.minRamGb();
        Integer mergedSsd = current.minSsdGb() != null ? current.minSsdGb() : previous.minSsdGb();
        Boolean mergedGpu = current.dedicatedGpu() != null ? current.dedicatedGpu() : previous.dedicatedGpu();
        Boolean mergedLight = current.lightweightPreferred() != null
            ? current.lightweightPreferred()
            : previous.lightweightPreferred();
        Integer mergedWeight = current.maxWeightGrams() != null ? current.maxWeightGrams() : previous.maxWeightGrams();

        Set<String> software = new LinkedHashSet<>(previous.mentionedSoftware());
        software.addAll(current.mentionedSoftware());

        List<String> keywords = !current.searchKeywords().isEmpty()
            ? current.searchKeywords()
            : previous.searchKeywords();

        return new AnalyzedRequirements(
            mergedUseCase,
            mergedMin,
            mergedMax,
            mergedBrand,
            mergedRam,
            mergedSsd,
            mergedGpu,
            mergedLight,
            mergedWeight,
            List.copyOf(software),
            keywords,
            current.compareIntent(),
            current.promptInjectionDetected(),
            current.greetingOnly() && !previous.hasActionableCriteria()
        );
    }

    private boolean detectPromptInjection(String normalized) {
        for (String marker : INJECTION_MARKERS) {
            if (normalized.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private boolean detectCompareIntent(String normalized) {
        return normalized.contains("so sanh")
            || normalized.contains("compare")
            || normalized.contains(" vs ")
            || normalized.contains("khac nhau")
            || normalized.contains("nen mua may nao hon")
            || normalized.contains("dang mua hon");
    }

    private List<String> detectSoftware(String normalized) {
        List<String> found = new ArrayList<>();
        if (normalized.contains("java")) found.add("Java");
        if (normalized.contains("spring")) found.add("Spring Boot");
        if (normalized.contains("docker")) found.add("Docker");
        if (normalized.contains("may ao") || normalized.contains("vmware") || normalized.contains("virtualbox") || normalized.contains("wsl")) {
            found.add("Virtual Machine");
        }
        if (normalized.contains("intellij") || normalized.contains("android studio")) found.add("IDE nặng");
        if (normalized.contains("photoshop")) found.add("Photoshop");
        if (normalized.contains("illustrator")) found.add("Illustrator");
        if (normalized.contains("premiere") || normalized.contains("after effects") || normalized.contains("davinci")) found.add("Video Editing");
        if (normalized.contains("blender") || normalized.contains("3ds max") || normalized.contains("autocad") || normalized.contains("revit")) found.add("3D / CAD");
        if (normalized.contains("figma")) found.add("Figma");
        if (normalized.contains("valorant") || normalized.contains("cs2") || normalized.contains("lol") || normalized.contains("cyberpunk") || normalized.contains("gta") || normalized.contains("genshin")) {
            found.add("PC Games");
        }
        if (normalized.contains("excel") || normalized.contains("word") || normalized.contains("powerpoint")) found.add("Office");
        return found;
    }

    private UseCase detectUseCase(String normalized, List<String> software) {
        if (normalized.contains("choi game") || normalized.contains("gaming") || normalized.contains("esport") || software.contains("PC Games")) {
            return UseCase.GAMING;
        }
        if (normalized.contains("do hoa") || normalized.contains("thiet ke") || normalized.contains("render")
            || normalized.contains("edit video") || normalized.contains("dung phim")
            || software.contains("Photoshop") || software.contains("Illustrator")
            || software.contains("Video Editing") || software.contains("3D / CAD")) {
            return UseCase.GRAPHIC_DESIGN;
        }
        if (normalized.contains("lap trinh") || normalized.contains("code") || normalized.contains("developer")
            || normalized.contains("dev") || normalized.contains("cntt") || normalized.contains("it ")
            || software.contains("Java") || software.contains("Spring Boot") || software.contains("Docker") || software.contains("Virtual Machine")) {
            return UseCase.PROGRAMMING;
        }
        if (normalized.contains("pin lau") || normalized.contains("mong nhe") || normalized.contains("di chuyen")
            || normalized.contains("de mang theo") || normalized.contains("ultrabook") || normalized.contains("nhe")) {
            return UseCase.PORTABLE;
        }
        if (normalized.contains("sinh vien") || normalized.contains("hoc tap") || normalized.contains("di hoc")) {
            return UseCase.STUDENT;
        }
        if (normalized.contains("van phong") || normalized.contains("doanh nhan") || normalized.contains("ke toan")
            || normalized.contains("cong so") || software.contains("Office")) {
            return UseCase.OFFICE;
        }
        return null;
    }

    private String detectBrand(String normalized) {
        for (String brand : KNOWN_BRANDS) {
            String token = brand.toLowerCase(Locale.ROOT);
            if (normalized.contains(token)) {
                return "MacBook".equals(brand) ? "Apple" : brand;
            }
        }
        return null;
    }

    private Integer detectRam(String normalized, UseCase useCase, List<String> software) {
        Matcher m = RAM_PATTERN.matcher(normalized);
        while (m.find()) {
            int val = Integer.parseInt(m.group(1));
            if (val == 8 || val == 16 || val == 32 || val == 64) {
                return val;
            }
        }
        if (software.contains("Docker") || software.contains("Virtual Machine") || software.contains("3D / CAD")) {
            return 16;
        }
        return null;
    }

    private Integer detectSsd(String normalized) {
        Matcher tb = SSD_TB_PATTERN.matcher(normalized);
        if (tb.find()) {
            return Integer.parseInt(tb.group(1)) * 1024;
        }
        Matcher gb = SSD_GB_PATTERN.matcher(normalized);
        if (gb.find()) {
            return Integer.parseInt(gb.group(1));
        }
        if (normalized.contains("512gb") || normalized.contains("512 gb")) {
            return 512;
        }
        return null;
    }

    private Boolean detectDedicatedGpu(String normalized, UseCase useCase, List<String> software) {
        if (normalized.contains("rtx") || normalized.contains("gtx") || normalized.contains("card roi")
            || normalized.contains("gpu roi") || normalized.contains("nvidia")) {
            return true;
        }
        if (useCase == UseCase.GAMING || software.contains("3D / CAD") || software.contains("Video Editing")) {
            return true;
        }
        return null;
    }

    private Boolean detectLightweight(String normalized, UseCase useCase) {
        if (normalized.contains("mong nhe") || normalized.contains("de mang theo")
            || normalized.contains("pin lau") || normalized.contains("nhe")
            || normalized.contains("ultrabook") || useCase == UseCase.PORTABLE) {
            return true;
        }
        return null;
    }

    private List<String> extractKeywords(String raw, String normalized) {
        List<String> keywords = new ArrayList<>();
        // Capture explicit SKUs or hardware models like A15-16, C16-32G, RTX 4060, i7, Ryzen 7, OLED
        Matcher tokenMatcher = Pattern.compile("\\b([A-Za-z]{1,4}\\d{2,4}(?:-[A-Za-z0-9]{1,6})?|rtx\\s*\\d{4}|ryzen\\s*\\d|core\\s*(?:i\\d|ultra\\s*\\d)|oled)\\b", Pattern.CASE_INSENSITIVE).matcher(raw);
        while (tokenMatcher.find()) {
            String token = tokenMatcher.group(1).trim();
            if (!token.isBlank() && !token.matches("(?i)^\\d+(gb|tb|tr|m)$")) {
                keywords.add(token);
            }
        }
        return keywords.stream().distinct().limit(5).toList();
    }

    private boolean isGreetingOnly(String normalized) {
        String trimmed = normalized.replaceAll("[^a-z0-9\\s]", "").trim();
        return trimmed.equals("xin chao")
            || trimmed.equals("chao")
            || trimmed.equals("chao ban")
            || trimmed.equals("chao shop")
            || trimmed.equals("hello")
            || trimmed.equals("hi")
            || trimmed.equals("hey");
    }

    private long parseMillions(String raw) {
        double val = Double.parseDouble(raw.replace(',', '.'));
        return Math.round(val * 1_000_000L);
    }

    private long parseExactVnd(String raw) {
        String digits = raw.replaceAll("[^0-9]", "");
        return Long.parseLong(digits);
    }

    public static String normalizeAscii(String input) {
        if (input == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD);
        String stripped = decomposed.replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
            .replace('đ', 'd')
            .replace('Đ', 'D');
        return stripped.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }
}
