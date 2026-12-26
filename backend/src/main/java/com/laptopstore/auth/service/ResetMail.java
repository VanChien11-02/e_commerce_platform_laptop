package com.laptopstore.auth.service;

import com.laptopstore.auth.repository.PasswordResetRepository;
import com.laptopstore.common.mail.MailSettings;
import jakarta.mail.internet.InternetAddress;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class ResetMail {
    private static final Logger LOG = LoggerFactory.getLogger(ResetMail.class);
    private final MailSettings settings;
    private final JavaMailSender sender;
    private final PasswordResetRepository requests;
    private final Clock clock;

    public ResetMail(MailSettings settings, JavaMailSender sender, PasswordResetRepository requests, Clock clock) {
        this.settings = settings;
        this.sender = sender;
        this.requests = requests;
        this.clock = clock;
    }

    @Async("resetMailExecutor")
    public void sendCode(long userId, UUID requestId, String email, String otp) {
        try {
            if (!requests.pending(userId, requestId, clock.instant())) return;
            send(email, "Mã xác minh đặt lại mật khẩu LaptopStore", """
                    <p>Chào bạn,</p>
                    <p>Mã đặt lại mật khẩu LaptopStore của bạn là <strong>%s</strong>.</p>
                    <p>Mã có hiệu lực trong 5 phút kể từ khi yêu cầu. Không chia sẻ mã này với bất kỳ ai.</p>
                    <p>Nếu bạn không yêu cầu đặt lại mật khẩu, hãy bỏ qua email này.</p>
                    """.formatted(otp));
        } catch (Exception failure) {
            LOG.warn("Không gửi được thư xác minh đặt lại mật khẩu.");
            requests.deliveryFailed(userId, requestId);
        }
    }

    @Async("resetMailExecutor")
    public void notifyChange(String email) {
        try {
            send(email, "Mật khẩu LaptopStore đã thay đổi", """
                    <p>Mật khẩu tài khoản LaptopStore của bạn vừa được đặt lại. Các phiên cũ đã kết thúc.</p>
                    <p>Nếu bạn không thực hiện thay đổi này, hãy liên hệ bộ phận hỗ trợ ngay.</p>
                    """);
        } catch (Exception failure) {
            LOG.warn("Không gửi được thư thông báo đổi mật khẩu.");
        }
    }

    private void send(String email, String subject, String html) throws Exception {
        var message = sender.createMimeMessage();
        var helper = new MimeMessageHelper(message, false, "UTF-8");
        helper.setFrom(settings.username(), settings.fromName());
        var recipient = new InternetAddress(email, true);
        if (recipient.isGroup() || !email.equals(recipient.getAddress())) throw new IllegalArgumentException();
        helper.setTo(recipient);
        helper.setSubject(subject);
        helper.setText(html, true);
        sender.send(message);
    }
}
