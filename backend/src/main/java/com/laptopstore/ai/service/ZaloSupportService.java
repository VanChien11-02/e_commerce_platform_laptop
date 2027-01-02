package com.laptopstore.ai.service;

import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.dto.AiChatDtos.AiChatConfigResponse.ZaloPublicConfig;
import com.laptopstore.ai.dto.ZaloHandoffDto;
import java.net.URI;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * Resolves verified Zalo support configuration and detects automatic human handoff triggers.
 */
@Service
public class ZaloSupportService {
    public static final String DEFAULT_BUTTON_LABEL = "Liên hệ nhân viên tư vấn qua Zalo";

    private final AiProperties properties;

    public ZaloSupportService(AiProperties properties) {
        this.properties = properties;
    }

    public ZaloPublicConfig getPublicConfig() {
        String url = resolveValidZaloUrl();
        String phone = normalizePhoneDisplay(properties.getZalo().getSupportPhone());
        boolean available = url != null;
        return new ZaloPublicConfig(
            available,
            url,
            phone,
            properties.getZalo().getDisplayName(),
            DEFAULT_BUTTON_LABEL
        );
    }

    public ZaloHandoffDto evaluate(
        String rawMessage,
        boolean noMatchingProducts,
        boolean outOfStockOnly,
        boolean aiUnavailable
    ) {
        ZaloPublicConfig cfg = getPublicConfig();
        String normalized = RequirementAnalyzer.normalizeAscii(rawMessage);

        String reason = null;
        String handoffMessage = null;

        if (aiUnavailable) {
            reason = "AI_UNAVAILABLE";
            handoffMessage = "Trợ lý AI hiện đang tạm gián đoạn. Bạn có thể trao đổi trực tiếp với nhân viên tư vấn của cửa hàng qua Zalo để được hỗ trợ ngay!";
        } else if (matchesHumanRequest(normalized)) {
            reason = "CUSTOMER_REQUESTED_HUMAN";
            handoffMessage = "Bạn có thể kết nối trực tiếp với nhân viên tư vấn của LaptopStore qua Zalo để được hỗ trợ nhanh chóng nhé!";
        } else if (matchesWarrantyOrComplaint(normalized)) {
            reason = "WARRANTY_OR_COMPLAINT";
            handoffMessage = "Đối với yêu cầu bảo hành, đổi trả hoặc khiếu nại đơn hàng, nhân viên chăm sóc khách hàng qua Zalo sẽ kiểm tra và hỗ trợ bạn trực tiếp.";
        } else if (matchesBulkOrder(normalized)) {
            reason = "BULK_ORDER";
            handoffMessage = "Với đơn hàng số lượng lớn hoặc báo giá doanh nghiệp, bạn vui lòng liên hệ trực tiếp nhân viên qua Zalo để nhận chính sách chiết khấu tốt nhất.";
        } else if (matchesPriceNegotiation(normalized)) {
            reason = "PRICE_NEGOTIATION";
            handoffMessage = "Để được tư vấn chi tiết hơn về chương trình ưu đãi, voucher hoặc chính sách giá, bạn có thể trao đổi trực tiếp với nhân viên của chúng mình qua Zalo nhé!";
        } else if (matchesStoreStockCheck(normalized)) {
            reason = "STORE_STOCK_CHECK";
            handoffMessage = "Để kiểm tra chính xác tình trạng máy trưng bày hoặc giữ hàng tại cửa hàng, bạn hãy nhắn trực tiếp cho nhân viên qua Zalo nhé!";
        } else if (noMatchingProducts) {
            reason = "NO_MATCHING_PRODUCTS";
            handoffMessage = "Hiện mình chưa tìm thấy mẫu laptop khớp hoàn toàn với yêu cầu trong danh mục online. Bạn có thể nhắn nhân viên qua Zalo để được tư vấn thêm mẫu sắp về kho.";
        } else if (outOfStockOnly) {
            reason = "OUT_OF_STOCK";
            handoffMessage = "Các mẫu phù hợp hiện đang tạm hết hàng trực tuyến. Bạn có thể liên hệ nhân viên qua Zalo để kiểm tra lịch nhập kho sớm nhất nhé!";
        }

        boolean recommended = reason != null;
        return new ZaloHandoffDto(
            recommended,
            cfg.available(),
            reason,
            handoffMessage,
            cfg.url(),
            cfg.phone(),
            DEFAULT_BUTTON_LABEL
        );
    }

    public String resolveValidZaloUrl() {
        String configuredUrl = properties.getZalo().getSupportUrl();
        if (configuredUrl != null && !configuredUrl.isBlank()) {
            if (isValidZaloUrl(configuredUrl)) {
                return configuredUrl;
            }
            return null;
        }
        String phoneDigits = extractPhoneDigits(properties.getZalo().getSupportPhone());
        if (phoneDigits != null) {
            return "https://zalo.me/" + phoneDigits;
        }
        return null;
    }

    private boolean isValidZaloUrl(String rawUrl) {
        try {
            URI uri = URI.create(rawUrl.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(scheme) || host == null) {
                return false;
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            return lowerHost.equals("zalo.me")
                || lowerHost.equals("oa.zalo.me")
                || lowerHost.endsWith(".zalo.me");
        } catch (Exception ignored) {
            return false;
        }
    }

    private String extractPhoneDigits(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        String digits = rawPhone.replaceAll("[^0-9]", "");
        if (digits.startsWith("84") && digits.length() >= 10 && digits.length() <= 12) {
            return "0" + digits.substring(2);
        }
        if (digits.length() >= 9 && digits.length() <= 11) {
            return digits;
        }
        return null;
    }

    private String normalizePhoneDisplay(String rawPhone) {
        if (rawPhone == null || rawPhone.isBlank()) {
            return null;
        }
        return rawPhone.trim();
    }

    private boolean matchesHumanRequest(String normalized) {
        return normalized.contains("gap nhan vien")
            || normalized.contains("nhan vien tu van")
            || normalized.contains("nguoi that")
            || normalized.contains("tu van vien")
            || normalized.contains("chat zalo")
            || normalized.contains("qua zalo")
            || normalized.contains("lien he zalo")
            || normalized.contains("zalo shop")
            || normalized.contains("lien he shop");
    }

    private boolean matchesPriceNegotiation(String normalized) {
        return normalized.contains("thuong luong")
            || normalized.contains("tra gia")
            || normalized.contains("bot gia")
            || normalized.contains("chiet khau")
            || normalized.contains("giam them")
            || normalized.contains("gia si");
    }

    private boolean matchesStoreStockCheck(String normalized) {
        return normalized.contains("tai cua hang")
            || normalized.contains("o cua hang")
            || normalized.contains("ra shop")
            || normalized.contains("xem truc tiep")
            || normalized.contains("chi nhanh")
            || normalized.contains("showroom")
            || normalized.contains("ton kho cua hang");
    }

    private boolean matchesBulkOrder(String normalized) {
        return normalized.contains("so luong lon")
            || normalized.contains("mua nhieu may")
            || normalized.contains("mua cho cong ty")
            || normalized.contains("doanh nghiep")
            || normalized.contains("bao gia so luong")
            || normalized.contains("10 may")
            || normalized.contains("20 may");
    }

    private boolean matchesWarrantyOrComplaint(String normalized) {
        return normalized.contains("bao hanh")
            || normalized.contains("khieu nai")
            || normalized.contains("doi tra")
            || normalized.contains("may bi loi")
            || normalized.contains("hong may")
            || normalized.contains("sua chua")
            || normalized.contains("phan anh");
    }
}
