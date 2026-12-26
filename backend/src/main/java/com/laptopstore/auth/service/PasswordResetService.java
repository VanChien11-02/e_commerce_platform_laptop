package com.laptopstore.auth.service;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.laptopstore.auth.repository.PasswordResetRepository;
import com.laptopstore.common.mail.MailSettings;
import com.laptopstore.user.api.LoginAccount;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.dto.response.UserProfile;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PasswordResetService {
    public enum Result { INVALID, SAME_PASSWORD, SUCCESS }
    public record Grant(UUID requestId, @JsonIgnore String token) {
        @Override
        public String toString() {
            return "Grant[ẩn]";
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger(PasswordResetService.class);
    private final SecureRandom random = new SecureRandom();
    private final PasswordResetRepository requests;
    private final UserAccountApi users;
    private final MailSettings settings;
    private final ResetMail mail;
    private final Clock clock;

    public PasswordResetService(PasswordResetRepository requests, UserAccountApi users, MailSettings settings,
                                ResetMail mail, Clock clock) {
        this.requests = requests;
        this.users = users;
        this.settings = settings;
        this.mail = mail;
        this.clock = clock;
    }

    private Optional<UserProfile> lock(String email) {
        return users.findLogin(email).filter(LoginAccount::enabled)
                .flatMap(account -> users.lockForLogin(account.id(), account.passwordHash()));
    }

    @Transactional
    public void request(String email) {
        var user = lock(email).orElse(null);
        if (user == null) return;
        var previous = requests.lock(user.id());
        var now = clock.instant();
        if (previous != null && (previous.hasGrant(now) || now.isBefore(previous.sent().plusSeconds(60)))) return;
        boolean restart = previous == null || !now.isBefore(previous.window().plusSeconds(900));
        if (!restart && previous.count() >= 5) return;

        var id = UUID.randomUUID();
        var code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        var hash = HexFormat.of().formatHex(otpHash(user.id(), id, code));
        requests.issue(user.id(), id, hash, now, restart ? 1 : previous.count() + 1,
                restart ? now : previous.window());
        afterCommit(() -> {
            try {
                mail.sendCode(user.id(), id, user.email(), code);
            } catch (TaskRejectedException full) {
                LOG.warn("Hàng đợi thư xác minh đã đầy.");
                requests.deliveryFailed(user.id(), id);
            }
        });
    }

    @Transactional
    public Optional<Grant> verify(String email, String otp) {
        if (email == null || email.isBlank() || otp == null || !otp.matches("[0-9]{6}")) return Optional.empty();
        var user = lock(email).orElse(null);
        if (user == null) return Optional.empty();
        var row = requests.lock(user.id());
        var now = clock.instant();
        if (row == null || row.otpHash() == null || !now.isBefore(row.otpExpires())) return Optional.empty();
        if (!MessageDigest.isEqual(otpHash(user.id(), row.id(), otp), HexFormat.of().parseHex(row.otpHash()))) {
            // Kết thúc giao dịch bình thường để lưu số lần sai trước khi trả 400.
            requests.failAttempt(user.id());
            return Optional.empty();
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        var token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        requests.grant(user.id(), tokenHash(token), now.plusSeconds(300));
        return Optional.of(new Grant(row.id(), token));
    }

    @Transactional
    public Result reset(String token, String requestId, String password) {
        if (token == null || !token.matches("[a-zA-Z0-9_-]{43}") || requestId == null) return Result.INVALID;
        var hash = tokenHash(token);
        var owner = requests.owner(hash);
        if (owner == null) return Result.INVALID;
        var user = users.lockForSession(owner).orElse(null);
        if (user == null) return Result.INVALID;

        // Cookie dùng chung giữa các tab. Kiểm tra lại cả mã yêu cầu riêng của tab sau khi khóa.
        var row = requests.lock(owner);
        if (row == null || !hash.equals(row.tokenHash()) || !row.id().toString().equals(requestId)
                || !row.hasGrant(clock.instant())) return Result.INVALID;
        if (!users.resetPassword(owner, password)) return Result.SAME_PASSWORD;
        afterCommit(() -> {
            try {
                mail.notifyChange(user.email());
            } catch (TaskRejectedException full) {
                LOG.warn("Hàng đợi thư thông báo đã đầy.");
            }
        });
        return Result.SUCCESS;
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private byte[] otpHash(long owner, UUID requestId, String code) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(Base64.getDecoder().decode(settings.otpSecretKey()), "HmacSHA256"));
            return mac.doFinal((owner + ":" + requestId + ":" + code).getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String tokenHash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
