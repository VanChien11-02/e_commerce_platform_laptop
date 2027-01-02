package com.laptopstore.config;

import com.laptopstore.ai.config.AiProperties;
import com.laptopstore.ai.service.ZaloSupportService;
import com.laptopstore.payment.config.PaymentProperties;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/system")
@SecurityRequirement(name = "bearerAuth")
public class SystemIntegrationsController {

    public record DeliveryStatus(
        String provider,
        String originAddress,
        String policyVersion,
        boolean googleConfigured
    ) {}

    public record MailStatus(
        boolean enabled,
        String host,
        int port,
        String fromName,
        boolean credentialsConfigured,
        boolean otpKeyConfigured
    ) {}

    public record PaymentStatus(
        String bankName,
        String accountNumber,
        String receivingAccount,
        String accountHolder,
        String supportPhone,
        boolean schedulerEnabled,
        String vietqrBankBin,
        String qrWindow
    ) {}

    public record AiStatus(
        boolean enabled,
        String model,
        boolean geminiConfigured,
        boolean zaloConfigured,
        String zaloDisplayName
    ) {}

    public record SystemIntegrationsStatus(
        DeliveryStatus delivery,
        MailStatus mail,
        PaymentStatus payment,
        AiStatus ai
    ) {}

    private final Environment env;
    private final PaymentProperties paymentProperties;
    private final AiProperties aiProperties;
    private final ZaloSupportService zaloSupportService;

    public SystemIntegrationsController(
        Environment env,
        PaymentProperties paymentProperties,
        AiProperties aiProperties,
        ZaloSupportService zaloSupportService
    ) {
        this.env = env;
        this.paymentProperties = paymentProperties;
        this.aiProperties = aiProperties;
        this.zaloSupportService = zaloSupportService;
    }

    @GetMapping("/integrations")
    @Operation(summary = "ADMIN · Trạng thái tích hợp dịch vụ ngoài (không lộ khóa bí mật)")
    public SystemIntegrationsStatus integrations() {
        String provider = env.getProperty("app.delivery.provider", "NONE").trim().toUpperCase();
        String originAddress = env.getProperty("app.delivery.origin-address", "");
        String policyVersion = env.getProperty("app.delivery.policy-version", "");
        boolean googleConfigured = hasText(env.getProperty("app.delivery.google.api-key"))
            && hasText(env.getProperty("app.delivery.google.origin-place-id"));

        boolean mailEnabled = env.getProperty("app.mail.enabled", Boolean.class, false);
        String mailHost = env.getProperty("app.mail.host", "smtp.gmail.com");
        int mailPort = env.getProperty("app.mail.port", Integer.class, 587);
        String fromName = env.getProperty("app.mail.from-name", "LaptopStore");
        boolean mailCreds = hasText(env.getProperty("app.mail.username"))
            && hasText(env.getProperty("app.mail.password"));
        boolean otpKeyConfigured = hasText(env.getProperty("app.mail.otp-secret-key"));

        String vietqrBankBin = paymentProperties.vietqrBankBin() == null ? "" : paymentProperties.vietqrBankBin().trim();

        boolean aiEnabled = aiProperties.isEnabled();
        String aiModel = aiProperties.getGemini().getModel();
        boolean geminiConfigured = hasText(aiProperties.getGemini().getApiKey());
        var zaloConfig = zaloSupportService.getPublicConfig();

        return new SystemIntegrationsStatus(
            new DeliveryStatus(provider, originAddress, policyVersion, googleConfigured),
            new MailStatus(mailEnabled, mailHost, mailPort, fromName, mailCreds, otpKeyConfigured),
            new PaymentStatus(
                paymentProperties.bankName(),
                paymentProperties.accountNumber(),
                paymentProperties.receivingAccount(),
                paymentProperties.accountHolder(),
                paymentProperties.supportPhone(),
                paymentProperties.scheduler().enabled(),
                vietqrBankBin,
                "08:00–20:30 (Asia/Ho_Chi_Minh)"
            ),
            new AiStatus(
                aiEnabled,
                aiModel,
                geminiConfigured,
                zaloConfig.available(),
                zaloConfig.displayName()
            )
        );
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
