package com.laptopstore.payment.service;

import com.laptopstore.common.AppException;
import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.payment.port.QrPaymentPolicy;
import com.laptopstore.payment.port.QrSessionTerms;
import com.laptopstore.payment.repository.BankTransactionRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class QrPaymentPolicyService implements QrPaymentPolicy {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final LocalTime QR_OPEN_TIME = LocalTime.of(8, 0);
    private static final LocalTime QR_CLOSE_TIME = LocalTime.of(20, 30);
    private static final long PAY_BY_SECONDS = 15L * 60L;
    private static final long HOLD_UNTIL_SECONDS = 30L * 60L;
    private static final String ORDER_STATUS_PENDING = "PENDING";
    private static final String PAYMENT_METHOD_QR = "QR";
    private static final String EXPIRED_TX_NOTE = "Đơn QR hết hạn giữ 30 phút — chờ hoàn thủ công";
    private static final String EXPIRE_REASON = "Hết hạn giữ hàng QR (30 phút)";
    private static final String NOTE_SEPARATOR = " · ";
    private static final String TRANSFER_CODE_PREFIX = "LT";
    private static final int MAX_TRANSFER_CODE_LENGTH = 32;
    private static final int RANDOM_SUFFIX_LENGTH = 4;
    private static final int MAX_TRANSFER_CODE_ATTEMPTS = 20;
    private static final String ALPHANUMERIC = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";

    private final SecureRandom random = new SecureRandom();
    private final PaymentClock paymentClock;
    private final OrderPaymentPort orderPaymentPort;
    private final BankTransactionRepository bankTransactionRepository;
    private final TransactionTemplate requiresNewTx;

    public QrPaymentPolicyService(
        PaymentClock paymentClock,
        OrderPaymentPort orderPaymentPort,
        BankTransactionRepository bankTransactionRepository,
        PlatformTransactionManager transactionManager
    ) {
        this.paymentClock = paymentClock;
        this.orderPaymentPort = orderPaymentPort;
        this.bankTransactionRepository = bankTransactionRepository;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Override
    public void assertWithinQrHours(Instant dbNow) {
        LocalTime localTime = dbNow.atZone(VN_ZONE).toLocalTime();
        if (localTime.isBefore(QR_OPEN_TIME) || !localTime.isBefore(QR_CLOSE_TIME)) {
            throw new AppException(
                HttpStatus.BAD_REQUEST,
                "QR_OUTSIDE_HOURS",
                "Cửa hàng nhận đơn chuyển khoản QR từ 08:00 đến trước 20:30 giờ Việt Nam."
            );
        }
    }

    @Override
    public void prepareBeforeStockLock(Long userId) {
        assertWithinQrHours(paymentClock.now());

        requiresNewTx.executeWithoutResult(status -> {
            Optional<Long> pendingOrderId = orderPaymentPort.findPendingQrOrderIdByUser(userId);
            if (pendingOrderId.isEmpty()) {
                return;
            }

            Optional<LockedQrOrder> lockedOpt = orderPaymentPort.lockOrderAndVariants(pendingOrderId.get());
            if (lockedOpt.isEmpty()) {
                return;
            }

            LockedQrOrder locked = lockedOpt.get();
            if (!ORDER_STATUS_PENDING.equals(locked.status()) || !PAYMENT_METHOD_QR.equals(locked.paymentMethod())) {
                return;
            }

            Instant dbNow = paymentClock.now();
            if (locked.holdUntil() != null && !locked.holdUntil().isAfter(dbNow)) {
                expireOverdueOrder(locked.id(), dbNow);
                return;
            }

            throw new AppException(
                HttpStatus.CONFLICT,
                "PENDING_QR_EXISTS",
                "Tài khoản đang có một đơn chuyển khoản QR chờ xử lý."
            );
        });
    }

    @Override
    @Transactional
    public QrSessionTerms issueTermsAfterStockLock(String orderCode) {
        Instant dbNow = paymentClock.now();
        assertWithinQrHours(dbNow);

        Instant payBy = dbNow.plusSeconds(PAY_BY_SECONDS);
        Instant holdUntil = dbNow.plusSeconds(HOLD_UNTIL_SECONDS);
        String transferCode = generateUniqueTransferCode(orderCode);
        return new QrSessionTerms(dbNow, payBy, holdUntil, transferCode);
    }

    private void expireOverdueOrder(Long orderId, Instant dbNow) {
        List<BankTransaction> transactions = bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(orderId);
        List<BankTransaction> toUpdate = new ArrayList<>();
        for (BankTransaction tx : transactions) {
            if (tx.getStatus() == BankTransactionStatus.VERIFIED && tx.getRefundStatus() == RefundStatus.NONE) {
                tx.setRefundStatus(RefundStatus.PENDING);
                tx.setRefundAmount(tx.getAmount());
                tx.setNote(appendNote(tx.getNote(), EXPIRED_TX_NOTE));
                toUpdate.add(tx);
            }
        }
        if (!toUpdate.isEmpty()) {
            bankTransactionRepository.saveAll(toUpdate);
        }
        orderPaymentPort.expireQrOrder(orderId, dbNow, null, EXPIRE_REASON);
    }

    private String generateUniqueTransferCode(String orderCode) {
        String base = buildBaseTransferCode(orderCode);
        if (!orderPaymentPort.existsTransferCode(base)) {
            return base;
        }

        int maxBaseLen = MAX_TRANSFER_CODE_LENGTH - RANDOM_SUFFIX_LENGTH;
        String truncatedBase = base.length() > maxBaseLen ? base.substring(0, maxBaseLen) : base;
        for (int attempt = 0; attempt < MAX_TRANSFER_CODE_ATTEMPTS; attempt++) {
            String candidate = truncatedBase + randomAlphanumeric(RANDOM_SUFFIX_LENGTH);
            if (!orderPaymentPort.existsTransferCode(candidate)) {
                return candidate;
            }
        }

        throw new AppException(
            HttpStatus.CONFLICT,
            "TRANSFER_CODE_CONFLICT",
            "Không thể tạo mã nội dung chuyển khoản duy nhất. Vui lòng thử lại."
        );
    }

    private String buildBaseTransferCode(String orderCode) {
        String normalized = orderCode == null
            ? ""
            : orderCode.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (normalized.startsWith("DH")) {
            normalized = normalized.substring(2);
        }
        String candidate = TRANSFER_CODE_PREFIX + normalized;
        return candidate.length() > MAX_TRANSFER_CODE_LENGTH
            ? candidate.substring(0, MAX_TRANSFER_CODE_LENGTH)
            : candidate;
    }

    private String randomAlphanumeric(int length) {
        StringBuilder builder = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            builder.append(ALPHANUMERIC.charAt(random.nextInt(ALPHANUMERIC.length())));
        }
        return builder.toString();
    }

    private static String appendNote(String existing, String addition) {
        if (addition == null || addition.isBlank()) {
            return existing;
        }
        String trimmedAddition = addition.trim();
        if (existing == null || existing.isBlank()) {
            return trimmedAddition;
        }
        return existing.trim() + NOTE_SEPARATOR + trimmedAddition;
    }
}
