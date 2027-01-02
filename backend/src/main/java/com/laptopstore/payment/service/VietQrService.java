package com.laptopstore.payment.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Generates standard NAPAS 247 / EMVCo VietQR payloads (with CRC-16/CCITT-FALSE)
 * and official VietQR QuickLink image URLs.
 */
@Service
public class VietQrService {
    private static final Pattern BANK_BIN_PATTERN = Pattern.compile("^\\d{6}$");
    private static final Pattern ACCOUNT_PATTERN = Pattern.compile("^[A-Za-z0-9]{4,30}$");
    private static final Set<String> ALLOWED_TEMPLATES = Set.of("compact2", "compact", "qr_only", "print");
    private static final String DEFAULT_TEMPLATE = "compact2";
    private static final String NAPAS_GUID = "A000000727";
    private static final String NAPAS_ACCOUNT_SERVICE = "QRIBFTTA";

    public record VietQrData(
        boolean enabled,
        String bankBin,
        String template,
        String imageUrl,
        String payload
    ) {
        public static VietQrData disabled(String bankBin, String template) {
            return new VietQrData(false, bankBin, template, null, null);
        }
    }

    public VietQrData buildForTransfer(
        String rawBankBin,
        String rawAccountNumber,
        String rawAccountHolder,
        String rawTemplate,
        Long amountVnd,
        String transferCode,
        boolean qrVisible
    ) {
        String bankBin = normalizeBankBin(rawBankBin);
        String template = normalizeTemplate(rawTemplate);
        String accountNumber = normalizeAccountNumber(rawAccountNumber);

        if (!qrVisible || bankBin == null || accountNumber == null) {
            return VietQrData.disabled(bankBin, template);
        }

        long safeAmount = amountVnd != null && amountVnd > 0 ? amountVnd : 0L;
        String safeTransferCode = sanitizeTransferContent(transferCode);
        String safeHolder = sanitizeAccountHolder(rawAccountHolder);

        String payload = buildEmvCoPayload(bankBin, accountNumber, safeAmount, safeTransferCode);
        String imageUrl = buildQuickLinkUrl(bankBin, accountNumber, template, safeAmount, safeTransferCode, safeHolder);
        return new VietQrData(true, bankBin, template, imageUrl, payload);
    }

    /**
     * Builds an EMVCo Merchant-Presented QR payload compliant with VietQR / NAPAS 247 specification.
     */
    public String buildEmvCoPayload(String bankBin, String accountNumber, long amountVnd, String addInfo) {
        String beneficiary = tlv("00", bankBin) + tlv("01", accountNumber);
        String merchantAccount = tlv("00", NAPAS_GUID)
            + tlv("01", beneficiary)
            + tlv("02", NAPAS_ACCOUNT_SERVICE);

        StringBuilder body = new StringBuilder();
        body.append(tlv("00", "01")); // Payload Format Indicator
        body.append(tlv("01", amountVnd > 0 ? "12" : "11")); // 12 = Dynamic QR, 11 = Static QR
        body.append(tlv("38", merchantAccount)); // VietQR / NAPAS Consumer Account Info
        body.append(tlv("53", "704")); // Currency VND (ISO 4217)
        if (amountVnd > 0) {
            body.append(tlv("54", Long.toString(amountVnd)));
        }
        body.append(tlv("58", "VN")); // Country code
        if (addInfo != null && !addInfo.isBlank()) {
            String additional = tlv("08", addInfo);
            body.append(tlv("62", additional));
        }
        body.append("6304"); // CRC tag + length

        String crc = crc16CcittFalse(body.toString());
        return body.append(crc).toString();
    }

    public String buildQuickLinkUrl(
        String bankBin,
        String accountNumber,
        String template,
        long amountVnd,
        String addInfo,
        String accountHolder
    ) {
        StringBuilder url = new StringBuilder();
        url.append("https://img.vietqr.io/image/")
            .append(bankBin)
            .append('-')
            .append(accountNumber)
            .append('-')
            .append(template)
            .append(".png");

        StringBuilder query = new StringBuilder();
        if (amountVnd > 0) {
            appendQuery(query, "amount", Long.toString(amountVnd));
        }
        if (addInfo != null && !addInfo.isBlank()) {
            appendQuery(query, "addInfo", addInfo);
        }
        if (accountHolder != null && !accountHolder.isBlank()) {
            appendQuery(query, "accountName", accountHolder);
        }
        if (!query.isEmpty()) {
            url.append('?').append(query);
        }
        return url.toString();
    }

    public static String normalizeBankBin(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = raw.trim();
        return BANK_BIN_PATTERN.matcher(clean).matches() ? clean : null;
    }

    public static String normalizeTemplate(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_TEMPLATE;
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return ALLOWED_TEMPLATES.contains(lower) ? lower : DEFAULT_TEMPLATE;
    }

    public static String normalizeAccountNumber(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = raw.replaceAll("[\\s-]+", "").trim();
        return ACCOUNT_PATTERN.matcher(clean).matches() ? clean : null;
    }

    public static String crc16CcittFalse(String input) {
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        int crc = 0xFFFF;
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format(Locale.ROOT, "%04X", crc & 0xFFFF);
    }

    private static String tlv(String tag, String value) {
        String safe = value == null ? "" : value;
        return tag + String.format(Locale.ROOT, "%02d", safe.length()) + safe;
    }

    private static void appendQuery(StringBuilder query, String key, String value) {
        if (!query.isEmpty()) {
            query.append('&');
        }
        query.append(key).append('=').append(URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20"));
    }

    private static String sanitizeTransferContent(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String ascii = toAscii(raw).replaceAll("[^A-Za-z0-9 _-]", "").replaceAll("\\s+", " ").trim();
        return ascii.length() > 50 ? ascii.substring(0, 50) : ascii;
    }

    private static String sanitizeAccountHolder(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String ascii = toAscii(raw).replaceAll("[^A-Za-z0-9 ]", " ").replaceAll("\\s+", " ").trim().toUpperCase(Locale.ROOT);
        return ascii.length() > 70 ? ascii.substring(0, 70) : ascii;
    }

    private static String toAscii(String input) {
        return Normalizer.normalize(input, Normalizer.Form.NFD)
            .replaceAll("\\p{InCombiningDiacriticalMarks}+", "")
            .replace('đ', 'd')
            .replace('Đ', 'D');
    }
}
