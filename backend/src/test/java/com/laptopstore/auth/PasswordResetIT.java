package com.laptopstore.auth;

import com.laptopstore.user.api.AccountClosureChecks;
import com.laptopstore.user.service.UserManagementService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties = {
        "app.mail.enabled=true", "app.mail.username=test@example.org", "app.mail.password=fixture",
        "app.mail.otp-secret-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class PasswordResetIT extends SessionHttpTestSupport {
    private static final String SEND = "/api/v1/auth/forgot-password";
    private static final String VERIFY = "/api/v1/auth/verify-otp";
    private static final String RESET = "/api/v1/auth/reset-password";
    private static final String TOKEN = "PASSWORD_RESET_TOKEN";
    private static final String REQUEST = "X-Reset-Request";
    private final LinkedBlockingQueue<MimeMessage> inbox = new LinkedBlockingQueue<>();
    private final String next = UUID.randomUUID().toString();
    @MockitoBean JavaMailSender mail;
    @MockitoBean AccountClosureChecks checks;
    @Autowired UserManagementService management;
    @Autowired ThreadPoolTaskExecutor resetMailExecutor;
    private MockHttpServletResponse login;
    private long id;

    @BeforeEach
    void setUp() throws Exception {
        when(mail.createMimeMessage()).thenAnswer(call -> new MimeMessage((Session) null));
        doAnswer(call -> inbox.add(call.getArgument(0))).when(mail).send(any(MimeMessage.class));
        login = signIn(true);
        id = body(login).at("/user/id").asLong();
    }

    @AfterEach
    void finishMailBeforeResettingMocks() {
        await().atMost(10, TimeUnit.SECONDS).until(() -> resetMailExecutor.getQueueSize() == 0
                && resetMailExecutor.getActiveCount() == 0);
    }

    @Test
    void rejectsNulEmailBeforeLoginAndPublicRecoveryQueries() throws Exception {
        var malformed = "name\0@example.org";
        mvc.perform(write("/api/v1/auth/login", login.getCookie(CSRF)).contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("email", malformed, "password", password))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        send(malformed).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(count()).isZero();
        me(login).andExpect(status().isOk());
    }

    @Test
    void invalidVerificationEmailDoesNotSpendAnAttemptOrThrowDatabaseError() throws Exception {
        var code = issue();
        mvc.perform(request(VERIFY, Map.of("email", "name\0@example.org", "otp", code)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_OTP"));
        verifyOtp(code).andExpect(status().isNoContent());
    }

    @Test
    void publicPostsRequireCsrfAndIgnoreStaleBearer() throws Exception {
        for (var path : List.of(SEND, VERIFY, RESET)) {
            mvc.perform(post(path).contentType("application/json").content("{}"))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        }
        send("malformed").andExpect(status().isBadRequest());
        var unknown = accepted("missing@example.org");
        db.update("update users set deleted_at = now() where id = ?", id);
        assertThat(accepted(email)).isEqualTo(unknown);
        assertThat(count()).isZero();
        db.update("update users set deleted_at = null, role = 'ADMIN' where id = ?", id);
        assertThat(accepted(" " + email.toUpperCase(java.util.Locale.ROOT) + " ")).isEqualTo(unknown);
        assertThat(accepted(email)).isEqualTo(unknown);
        verifyOtp(readCode()).andExpect(status().isNoContent());
        assertThat(count()).isOne();
    }

    @Test
    void ipQuotaIncludesUnknownAccountsAndIgnoresForwardedHeaders() throws Exception {
        for (int i = 0; i < 30; i++) {
            send(UUID.randomUUID() + "@example.org").andExpect(status().isAccepted());
        }
        send(email).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.fieldErrors").isMap()).andExpect(jsonPath("$.fieldErrors").isEmpty());
        when(clock.instant()).thenReturn(START.plusSeconds(900));
        accepted(email);
    }

    @Test
    void resendingRespectsBothWindowsAndNeverReplacesLiveGrant() throws Exception {
        String code = issue();
        when(clock.instant()).thenReturn(START.plusSeconds(59));
        accepted(email);
        assertThat(count()).isOne();
        for (int i = 1; i < 5; i++) {
            when(clock.instant()).thenReturn(START.plusSeconds(i * 60));
            var previous = code;
            code = issue();
            if (!previous.equals(code)) invalidOtp(previous);
        }
        when(clock.instant()).thenReturn(START.plusSeconds(899));
        accepted(email);
        assertThat(count()).isEqualTo(5);
        when(clock.instant()).thenReturn(START.plusSeconds(900));
        var verified = verifyOtp(issue()).andExpect(status().isNoContent()).andReturn().getResponse();
        when(clock.instant()).thenReturn(START.plusSeconds(960));
        accepted(email);
        assertThat(count()).isOne();
        reset(verified, next).andExpect(status().isNoContent());
    }

    @Test
    void fifthFailureInvalidatesCodeButDoesNotLockLogin() throws Exception {
        var code = issue();
        var wrong = code.equals("000000") ? "000001" : "000000";
        for (int i = 1; i <= 5; i++) {
            invalidOtp(wrong);
            assertThat(db.queryForObject("select failed_attempts from password_reset_requests where user_id = ?",
                    Integer.class, id)).isEqualTo(i);
        }
        invalidOtp(code);
        me(signIn(false)).andExpect(status().isOk());
    }

    @Test
    void otpAndGrantExpireAtFiveMinutes() throws Exception {
        var code = issue();
        when(clock.instant()).thenReturn(START.plusSeconds(300));
        invalidOtp(code);
        var grant = verifyOtp(issue()).andExpect(status().isNoContent()).andReturn().getResponse();
        when(clock.instant()).thenReturn(START.plusSeconds(600));
        reset(grant, next).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_RESET_TOKEN"));
    }

    @Test
    void onlyOneConcurrentSendVerificationAndResetWins() throws Exception {
        var other = signIn(false);
        race(() -> send(email), 202, 202);
        assertThat(count()).isOne();
        var code = readCode();
        var verified = race(() -> verifyOtp(code), 204, 400);
        var token = verified.getCookie(TOKEN);
        assertThat(token.isHttpOnly() && token.getSecure()).isTrue();
        assertThat(token.getPath()).isEqualTo(RESET);
        assertThat(token.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(token.getMaxAge()).isEqualTo(300);
        assertThat(token.getValue().matches("[a-zA-Z0-9_-]{43}")).isTrue();
        var hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getValue().getBytes(UTF_8)));
        assertThat(db.queryForObject("""
                select otp_hash is null and reset_token_hash = ? from password_reset_requests where user_id = ?
                """, Boolean.class, hash, id)).isTrue();
        var done = race(() -> reset(verified, "  " + next + " "), 204, 400);
        assertThat(done.getCookie(TOKEN).getMaxAge()).isZero();
        assertThat(done.getCookie(CSRF).getValue().equals(login.getCookie(CSRF).getValue())).isFalse();
        assertThat(done.getContentLength()).isZero();
        for (var old : List.of(login, other)) {
            me(old).andExpect(status().isUnauthorized());
            refresh(old).andExpect(status().isUnauthorized());
        }
        me(signIn(false, email, next)).andExpect(status().isOk());
        var notice = inbox.poll(5, TimeUnit.SECONDS);
        assertThat(notice != null && !notice.getContent().toString().contains(next)
                && !notice.getContent().toString().contains(code)).isTrue();
    }

    @Test
    void passwordValidationAndForeignTabDoNotConsumeToken() throws Exception {
        var grant = verifyOtp(issue()).andExpect(status().isNoContent()).andReturn().getResponse();
        mvc.perform(request(RESET, Map.of("newPassword", next)).cookie(grant.getCookie(TOKEN))
                        .header(REQUEST, UUID.randomUUID().toString()))
                .andExpect(status().isBadRequest()).andExpect(cookie().doesNotExist(TOKEN));
        for (String bad : List.of(" 1234567 ", "ệ".repeat(25))) {
            reset(grant, bad).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        reset(grant, password).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_SAME_AS_CURRENT"))
                .andExpect(jsonPath("$.fieldErrors.newPassword").isNotEmpty())
                .andExpect(cookie().doesNotExist(TOKEN));
        reset(grant, next).andExpect(status().isNoContent());
    }

    @Test
    void rollbackDuringRevocationKeepsPasswordSessionAndGrant() throws Exception {
        var grant = verifyOtp(issue()).andExpect(status().isNoContent()).andReturn().getResponse();
        db.execute("alter table auth_sessions add constraint reject_revoke check (revoked_at is null) not valid");
        try {
            reset(grant, next).andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.status").value(500))
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                    .andExpect(jsonPath("$.message").value("Hệ thống đang gặp sự cố. Vui lòng thử lại sau."))
                    .andExpect(jsonPath("$.fieldErrors").isMap()).andExpect(jsonPath("$.fieldErrors").isEmpty())
                    .andExpect(cookie().doesNotExist(TOKEN));
        } finally {
            db.execute("alter table auth_sessions drop constraint reject_revoke");
        }
        me(login).andExpect(status().isOk());
        signIn(false);
        reset(grant, next).andExpect(status().isNoContent());
    }

    @Test
    void profileChangeRevokesPendingCodeAndDatabaseRejectsInconsistentStates() throws Exception {
        var code = issue();
        for (String invalid : List.of("failed_attempts = 6", "send_count = 0", "otp_expires_at = null",
                "reset_token_hash = 'bad'", "reset_token_hash = 'bad', reset_expires_at = now()")) {
            assertThatThrownBy(() -> db.update("update password_reset_requests set " + invalid + " where user_id = ?", id))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        mvc.perform(update(PASSWORD, login, Map.of("currentPassword", password, "newPassword", next)))
                .andExpect(status().isNoContent());
        invalidOtp(code);
    }

    @Test
    void restoreDoesNotReviveOtpOrGrant() throws Exception {
        var code = issue();
        management.deactivate(id);
        management.restore(id);
        invalidOtp(code);
        when(clock.instant()).thenReturn(START.plusSeconds(60));
        var grant = verifyOtp(issue()).andExpect(status().isNoContent()).andReturn().getResponse();
        management.deactivate(id);
        management.restore(id);
        reset(grant, next).andExpect(status().isBadRequest());
    }

    @Test
    void delayedSmtpFailureCannotCancelANewerRequest() throws Exception {
        var sending = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            sending.countDown();
            release.await(10, TimeUnit.SECONDS);
            throw new MailSendException("fixture");
        }).doAnswer(call -> inbox.add(call.getArgument(0))).when(mail).send(any(MimeMessage.class));
        String code;
        try {
            accepted(email);
            assertThat(sending.await(5, TimeUnit.SECONDS)).isTrue();
            when(clock.instant()).thenReturn(START.plusSeconds(60));
            code = issue();
        } finally {
            release.countDown();
        }
        finishMailBeforeResettingMocks();
        verifyOtp(code).andExpect(status().isNoContent());
    }

    @Test
    void smtpFailureClearsOnlyCodeAndKeepsCooldown() throws Exception {
        doThrow(new MailSendException("fixture")).when(mail).send(any(MimeMessage.class));
        accepted(email);
        await().atMost(5, TimeUnit.SECONDS).until(() -> db.queryForObject(
                "select otp_hash is null from password_reset_requests where user_id = ?", Boolean.class, id));
        accepted(email);
        assertThat(count()).isOne();
        when(clock.instant()).thenReturn(START.plusSeconds(60));
        accepted(email);
        assertThat(count()).isEqualTo(2);
    }

    private MockHttpServletResponse race(Callable<ResultActions> action, int success, int other) throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var gate = new CyclicBarrier(2);
            Callable<MockHttpServletResponse> run = () -> {
                gate.await(5, TimeUnit.SECONDS);
                return action.call().andReturn().getResponse();
            };
            var a = pool.submit(run);
            var b = pool.submit(run);
            var first = a.get(15, TimeUnit.SECONDS);
            var second = b.get(15, TimeUnit.SECONDS);
            assertThat(List.of(first.getStatus(), second.getStatus())).containsExactlyInAnyOrder(success, other);
            return first.getStatus() == success ? first : second;
        }
    }

    private MockHttpServletRequestBuilder request(String path, Object data) throws Exception {
        return write(path, login.getCookie(CSRF)).header("Authorization", "Bearer stale")
                .header("X-Forwarded-For", UUID.randomUUID().toString())
                .with(req -> { req.setRemoteAddr("192.0.2." + id); return req; })
                .contentType("application/json").content(json.writeValueAsBytes(data));
    }

    private ResultActions send(String address) throws Exception {
        return mvc.perform(request(SEND, Map.of("email", address)));
    }

    private String accepted(String address) throws Exception {
        var result = send(address).andExpect(status().isAccepted()).andReturn().getResponse();
        var data = body(result);
        assertThat(data.fieldNames()).toIterable().containsExactly("message");
        return data.get("message").asText();
    }

    private String issue() throws Exception {
        accepted(email);
        return readCode();
    }

    private String readCode() throws Exception {
        var message = inbox.poll(5, TimeUnit.SECONDS);
        assertThat(message).isNotNull();
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo(email);
        var code = Pattern.compile("<strong>([0-9]{6})</strong>").matcher(message.getContent().toString());
        assertThat(code.find()).isTrue();
        return code.group(1);
    }

    private int count() {
        return db.queryForObject("select coalesce(sum(send_count),0) from password_reset_requests where user_id = ?",
                Integer.class, id);
    }

    private ResultActions verifyOtp(String code) throws Exception {
        return mvc.perform(request(VERIFY, Map.of("email", email, "otp", code)));
    }

    private void invalidOtp(String code) throws Exception {
        verifyOtp(code).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_OR_EXPIRED_OTP"));
    }

    private ResultActions reset(MockHttpServletResponse grant, String value) throws Exception {
        return mvc.perform(request(RESET, Map.of("newPassword", value))
                .cookie(grant.getCookie(TOKEN)).header(REQUEST, grant.getHeader(REQUEST)));
    }
}
