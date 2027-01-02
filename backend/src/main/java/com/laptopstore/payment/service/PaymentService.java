package com.laptopstore.payment.service;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.payment.config.PaymentProperties;
import com.laptopstore.payment.dto.BankInfoResponse;
import com.laptopstore.payment.dto.BankTransactionResponse;
import com.laptopstore.payment.dto.ExpireOverdueResponse;
import com.laptopstore.payment.dto.OrderMoneyResponse;
import com.laptopstore.payment.dto.OrderPaymentDetailResponse;
import com.laptopstore.payment.dto.QrOrderQueueItemResponse;
import com.laptopstore.payment.dto.RecordBankTransactionRequest;
import com.laptopstore.payment.dto.ReportTransferResponse;
import com.laptopstore.payment.dto.UpdateRefundRequest;
import com.laptopstore.payment.dto.VerifyQrOrderRequest;
import com.laptopstore.payment.dto.VerifyQrOrderResponse;
import com.laptopstore.payment.dto.VerifyQrOutcome;
import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.exception.PaymentDbExceptions;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.payment.port.LockedQrOrder;
import com.laptopstore.payment.port.OrderPaymentDetailView;
import com.laptopstore.payment.port.OrderPaymentPort;
import com.laptopstore.payment.port.PaymentClock;
import com.laptopstore.payment.port.QrOrderQueueItem;
import com.laptopstore.payment.repository.BankTransactionOrderRef;
import com.laptopstore.payment.repository.BankTransactionRepository;
import com.laptopstore.payment.repository.PaymentActor;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private static final String PAYMENT_METHOD_QR = "QR";
    private static final String ORDER_STATUS_PENDING = "PENDING";
    private static final String ORDER_STATUS_CONFIRMED = "CONFIRMED";
    private static final String ORDER_STATUS_SHIPPING = "SHIPPING";
    private static final String ORDER_STATUS_DELIVERED = "DELIVERED";
    private static final String ORDER_STATUS_CANCELLED = "CANCELLED";
    private static final String ORDER_STATUS_RETURNING = "RETURNING";
    private static final String ORDER_STATUS_RETURNED = "RETURNED";
    private static final String PAYMENT_STATUS_UNPAID = "UNPAID";
    private static final String PAYMENT_STATUS_PENDING_VERIFICATION = "PENDING_VERIFICATION";
    private static final String PAYMENT_STATUS_PAID = "PAID";
    private static final String PAYMENT_STATUS_EXPIRED = "EXPIRED";
    private static final String PAYMENT_STATUS_REVIEW_REQUIRED = "REVIEW_REQUIRED";
    private static final String EXPIRE_REASON = "Hết hạn giữ hàng QR (30 phút)";
    private static final String EXPIRED_TX_NOTE = "Đơn QR hết hạn giữ 30 phút — chờ hoàn thủ công";
    private static final String NOTE_SEPARATOR = " · ";

    private static final Comparator<BankTransaction> DISPLAY_TX_ORDER = Comparator
        .comparing(BankTransaction::getCreditedAt, Comparator.nullsLast(Comparator.reverseOrder()))
        .thenComparing(BankTransaction::getId, Comparator.nullsLast(Comparator.reverseOrder()));

    private final PaymentProperties paymentProperties;
    private final PaymentClock paymentClock;
    private final OrderPaymentPort orderPaymentPort;
    private final BankTransactionRepository bankTransactionRepository;
    private final VietQrService vietQrService;
    private final TransactionTemplate requiresNewTx;

    public PaymentService(
        PaymentProperties paymentProperties,
        PaymentClock paymentClock,
        OrderPaymentPort orderPaymentPort,
        BankTransactionRepository bankTransactionRepository,
        PlatformTransactionManager transactionManager
    ) {
        this(
            paymentProperties,
            paymentClock,
            orderPaymentPort,
            bankTransactionRepository,
            new VietQrService(),
            transactionManager
        );
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PaymentService(
        PaymentProperties paymentProperties,
        PaymentClock paymentClock,
        OrderPaymentPort orderPaymentPort,
        BankTransactionRepository bankTransactionRepository,
        VietQrService vietQrService,
        PlatformTransactionManager transactionManager
    ) {
        this.paymentProperties = paymentProperties;
        this.paymentClock = paymentClock;
        this.orderPaymentPort = orderPaymentPort;
        this.bankTransactionRepository = bankTransactionRepository;
        this.vietQrService = vietQrService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.requiresNewTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    @Transactional(readOnly = true)
    public OrderPaymentDetailResponse getOrderPaymentDetail(Long orderId, PaymentActor actor) {
        OrderPaymentDetailView detail = orderPaymentPort.findOrderPaymentDetail(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));

        if (!actor.isAdmin() && !Objects.equals(actor.id(), detail.userId())) {
            throw new AppException(PaymentErrorCode.FORBIDDEN);
        }

        Instant serverNow = paymentClock.now();
        boolean waitingTransfer = PAYMENT_METHOD_QR.equals(detail.paymentMethod())
            && ORDER_STATUS_PENDING.equals(detail.status())
            && PAYMENT_STATUS_UNPAID.equals(detail.paymentStatus())
            && detail.reportedAt() == null
            && detail.payBy() != null
            && serverNow.isBefore(detail.payBy());

        List<OrderPaymentDetailResponse.OrderItemSummary> items = detail.items().stream()
            .map(OrderPaymentDetailResponse.OrderItemSummary::fromView)
            .toList();

        List<OrderPaymentDetailResponse.CustomerMatchedTransactionSummary> matchedTransactions =
            bankTransactionRepository.findByOrderIdOrderByCreditedAtDescIdDesc(orderId).stream()
                .filter(tx -> tx.getStatus() == BankTransactionStatus.VERIFIED)
                .map(OrderPaymentDetailResponse.CustomerMatchedTransactionSummary::fromEntity)
                .toList();

        return new OrderPaymentDetailResponse(
            detail.orderId(),
            detail.orderCode(),
            detail.status(),
            detail.paymentMethod(),
            detail.paymentStatus(),
            detail.transferCode(),
            detail.totalDue(),
            detail.createdAt(),
            detail.payBy(),
            detail.holdUntil(),
            detail.reportedAt(),
            OrderMoneyResponse.fromView(detail.money()),
            toBankInfo(detail.totalDue(), detail.transferCode(), waitingTransfer),
            serverNow,
            waitingTransfer,
            waitingTransfer,
            waitingTransfer,
            items,
            matchedTransactions
        );
    }

    @Transactional
    public ReportTransferResponse reportTransfer(Long orderId, PaymentActor actor) {
        LockedQrOrder order = orderPaymentPort.lockOrderAndVariants(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));

        if (!Objects.equals(actor.id(), order.userId())) {
            throw new AppException(PaymentErrorCode.FORBIDDEN);
        }

        if (!PAYMENT_METHOD_QR.equals(order.paymentMethod()) || !ORDER_STATUS_PENDING.equals(order.status())) {
            throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
        }

        Instant dbNow = paymentClock.now();

        if (order.reportedAt() != null) {
            if (order.holdUntil() != null && dbNow.isBefore(order.holdUntil())) {
                return new ReportTransferResponse(
                    order.id(),
                    order.orderCode(),
                    order.status(),
                    order.paymentStatus(),
                    order.reportedAt(),
                    order.payBy(),
                    order.holdUntil(),
                    true
                );
            }
            throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
        }

        if (!PAYMENT_STATUS_UNPAID.equals(order.paymentStatus())) {
            throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
        }

        if (order.payBy() == null || !dbNow.isBefore(order.payBy())) {
            throw new AppException(PaymentErrorCode.QR_PAYBY_EXPIRED);
        }

        orderPaymentPort.markReported(orderId, dbNow);
        return new ReportTransferResponse(
            order.id(),
            order.orderCode(),
            order.status(),
            PAYMENT_STATUS_PENDING_VERIFICATION,
            dbNow,
            order.payBy(),
            order.holdUntil(),
            false
        );
    }

    @Transactional(readOnly = true)
    public List<QrOrderQueueItemResponse> listQrOrdersQueue(String statusFilter, String paymentStatusFilter) {
        List<QrOrderQueueItem> queue = orderPaymentPort.listQrOrdersQueue(statusFilter, paymentStatusFilter);
        return queue.stream()
            .map(item -> new QrOrderQueueItemResponse(
                item.orderId(),
                item.orderCode(),
                item.userId(),
                item.status(),
                item.paymentStatus(),
                item.transferCode(),
                item.totalDue(),
                item.createdAt(),
                item.payBy(),
                item.holdUntil(),
                item.reportedAt(),
                OrderMoneyResponse.fromView(item.money()),
                item.items().stream()
                    .map(OrderPaymentDetailResponse.OrderItemSummary::fromView)
                    .toList()
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    public List<BankTransactionResponse> listBankTransactions(
        BankTransactionStatus status,
        RefundStatus refundStatus,
        Long orderId,
        String keyword
    ) {
        return bankTransactionRepository.search(status, refundStatus, orderId, keyword).stream()
            .map(BankTransactionResponse::fromEntity)
            .toList();
    }

    @Transactional
    public BankTransactionResponse recordBankTransaction(Long adminId, RecordBankTransactionRequest request) {
        if (request == null) {
            throw new AppException(PaymentErrorCode.INVALID_PARAMETER);
        }

        String receivingAccount = request.receivingAccount() == null ? "" : request.receivingAccount().trim();
        String bankReference = request.bankReference() == null
            ? ""
            : request.bankReference().trim().toUpperCase(Locale.ROOT);
        if (receivingAccount.isEmpty() || bankReference.isEmpty() || request.creditedAt() == null || request.content() == null) {
            throw new AppException(PaymentErrorCode.INVALID_PARAMETER);
        }

        if (request.amount() == null || request.amount() <= 0) {
            throw new AppException(PaymentErrorCode.INVALID_AMOUNT);
        }

        if (bankTransactionRepository.existsByReceivingAccountAndBankReference(receivingAccount, bankReference)) {
            throw new AppException(PaymentErrorCode.DUPLICATE_BANK_REF);
        }

        String content = request.content().trim();
        String note = request.note() == null ? null : request.note().trim();

        BankTransaction tx = new BankTransaction();
        tx.setReceivingAccount(receivingAccount);
        tx.setBankReference(bankReference);
        tx.setAmount(request.amount());
        tx.setTransferNote(content);
        tx.setCreditedAt(request.creditedAt());
        tx.setStatus(BankTransactionStatus.UNMATCHED);
        tx.setRefundStatus(RefundStatus.NONE);
        tx.setRefundAmount(0L);
        tx.setRecordedBy(adminId);
        tx.setRecordedAt(paymentClock.now());
        tx.setNote(note);

        return BankTransactionResponse.fromEntity(saveAndFlushTranslating(tx));
    }

    @Transactional
    public VerifyQrOrderResponse verifyQrOrder(Long orderId, Long adminId, VerifyQrOrderRequest request) {
        List<Long> uniqueIds = extractUniqueTransactionIds(request);

        LockedQrOrder order = orderPaymentPort.lockOrderAndVariants(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));

        if (!PAYMENT_METHOD_QR.equals(order.paymentMethod())) {
            throw new AppException(PaymentErrorCode.NOT_QR_ORDER);
        }

        List<BankTransaction> lockedTxs = bankTransactionRepository.findAllByIdsOrOrderIdOrderByIdAscForUpdate(uniqueIds, orderId);
        Map<Long, BankTransaction> lockedById = new LinkedHashMap<>();
        for (BankTransaction tx : lockedTxs) {
            lockedById.put(tx.getId(), tx);
        }

        List<BankTransaction> selectedTxs = new ArrayList<>(uniqueIds.size());
        for (Long txId : uniqueIds) {
            BankTransaction tx = lockedById.get(txId);
            if (tx == null) {
                throw new AppException(PaymentErrorCode.TX_NOT_FOUND);
            }
            if (tx.getRefundStatus() == RefundStatus.REFUNDED) {
                throw new AppException(PaymentErrorCode.TRANSFER_LOCKED);
            }
            if (tx.getOrderId() != null || tx.getStatus() == BankTransactionStatus.VERIFIED) {
                throw new AppException(PaymentErrorCode.TX_ALREADY_USED);
            }
            if (tx.getRefundStatus() == RefundStatus.PENDING) {
                throw new AppException(PaymentErrorCode.TX_REFUND_IN_PROGRESS);
            }
            selectedTxs.add(tx);
        }

        Instant dbNow = paymentClock.now();

        List<BankTransaction> existingVerifiedTxs = lockedTxs.stream()
            .filter(tx -> orderId.equals(tx.getOrderId()) && tx.getStatus() == BankTransactionStatus.VERIFIED)
            .toList();

        List<BankTransaction> allVerified = new ArrayList<>(existingVerifiedTxs.size() + selectedTxs.size());
        allVerified.addAll(existingVerifiedTxs);
        allVerified.addAll(selectedTxs);

        if (ORDER_STATUS_PENDING.equals(order.status())) {
            if (order.holdUntil() == null) {
                throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
            }
            if (!order.holdUntil().isAfter(dbNow)) {
                return handleExpiredLatePayment(order, adminId, dbNow, existingVerifiedTxs, selectedTxs, allVerified);
            }
            return handleActivePendingOrder(order, adminId, dbNow, selectedTxs, allVerified);
        }

        if (ORDER_STATUS_CANCELLED.equals(order.status())) {
            return handleLatePaymentForFixedOrder(
                order,
                adminId,
                dbNow,
                selectedTxs,
                allVerified,
                VerifyQrOutcome.CANCELLED_LATE_PAYMENT,
                "Tiền về sau khi đơn " + order.orderCode() + " đã hủy — chờ hoàn thủ công",
                "Đơn đã hủy; đã ghi nhận giao dịch chuyển muộn và đưa vào chờ hoàn thủ công.",
                0L
            );
        }

        if (isPaidOrFulfillmentStatus(order.status())) {
            long newlySelectedTotal = selectedTxs.stream().mapToLong(BankTransaction::getAmount).sum();
            return handleLatePaymentForFixedOrder(
                order,
                adminId,
                dbNow,
                selectedTxs,
                allVerified,
                VerifyQrOutcome.DUPLICATE_PAYMENT_PENDING_REFUND,
                "Chuyển trùng/chuyển thêm sau khi đơn " + order.orderCode() + " đã thanh toán — chờ hoàn thủ công",
                "Đơn đã thanh toán trước đó; đã ghi nhận giao dịch chuyển trùng và đưa vào chờ hoàn thủ công.",
                newlySelectedTotal
            );
        }

        throw new AppException(PaymentErrorCode.INVALID_QR_STATE);
    }

    @Transactional
    public BankTransactionResponse updateRefund(Long txId, Long adminId, UpdateRefundRequest request) {
        if (request == null || (request.status() != RefundStatus.PENDING && request.status() != RefundStatus.REFUNDED)) {
            throw new AppException(PaymentErrorCode.INVALID_REFUND_STATUS);
        }
        if (request.refundAmount() == null || request.refundAmount() <= 0) {
            throw new AppException(PaymentErrorCode.INVALID_REFUND_AMOUNT);
        }

        String refundRef = request.refundReference() == null
            ? null
            : request.refundReference().trim().toUpperCase(Locale.ROOT);
        if (request.status() == RefundStatus.REFUNDED && (refundRef == null || refundRef.isEmpty())) {
            throw new AppException(PaymentErrorCode.REFUND_REF_REQUIRED);
        }

        BankTransactionOrderRef orderRef = bankTransactionRepository.findOrderRefById(txId)
            .orElseThrow(() -> new AppException(PaymentErrorCode.TX_NOT_FOUND));

        Long initialOrderId = orderRef.orderId();
        LockedQrOrder lockedOrder = null;
        List<BankTransaction> orderTxs = List.of();
        BankTransaction tx;

        if (initialOrderId != null) {
            lockedOrder = orderPaymentPort.lockOrderAndVariants(initialOrderId)
                .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
            orderTxs = bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(initialOrderId);
            tx = orderTxs.stream()
                .filter(candidate -> txId.equals(candidate.getId()))
                .findFirst()
                .orElseThrow(() -> new AppException(PaymentErrorCode.TX_NOT_FOUND));
        } else {
            tx = bankTransactionRepository.findByIdForUpdate(txId)
                .orElseThrow(() -> new AppException(PaymentErrorCode.TX_NOT_FOUND));
            if (tx.getOrderId() != null) {
                throw new AppException(PaymentErrorCode.DATA_CONFLICT);
            }
        }

        if (tx.getRefundStatus() == RefundStatus.REFUNDED) {
            throw new AppException(PaymentErrorCode.TRANSFER_LOCKED);
        }

        if (request.refundAmount() > tx.getAmount()) {
            throw new AppException(PaymentErrorCode.INVALID_REFUND_AMOUNT);
        }

        if (lockedOrder != null) {
            validateOrderRefundGuard(lockedOrder, orderTxs, tx, request.status(), request.refundAmount());
        } else {
            validateUnmatchedRefundGuard(tx, request.status(), request.refundAmount());
        }

        if (request.status() == RefundStatus.REFUNDED) {
            if (bankTransactionRepository.existsByRefundReference(refundRef)) {
                throw new AppException(PaymentErrorCode.DUPLICATE_REFUND_REF);
            }
            tx.setRefundReference(refundRef);
            tx.setRefundedBy(adminId);
            tx.setRefundedAt(paymentClock.now());
        }

        tx.setRefundStatus(request.status());
        tx.setRefundAmount(request.refundAmount());
        if (request.note() != null && !request.note().isBlank()) {
            tx.setNote(appendNote(tx.getNote(), request.note()));
        }

        return BankTransactionResponse.fromEntity(saveAndFlushTranslating(tx));
    }

    public ExpireOverdueResponse expireOverdueQrOrders(Long actorId) {
        List<Long> overdueOrderIds = orderPaymentPort.findOverduePendingQrOrderIds(paymentClock.now());
        List<Long> expiredOrderIds = new ArrayList<>();

        for (Long orderId : overdueOrderIds) {
            try {
                Boolean expired = requiresNewTx.execute(status -> expireSingleOverdueOrder(orderId, actorId));
                if (Boolean.TRUE.equals(expired)) {
                    expiredOrderIds.add(orderId);
                }
            } catch (RuntimeException ex) {
                log.warn("Failed to expire overdue QR order {}: {}", orderId, ex.getMessage(), ex);
            }
        }

        return new ExpireOverdueResponse(expiredOrderIds.size(), expiredOrderIds);
    }

    private boolean expireSingleOverdueOrder(Long orderId, Long actorId) {
        Optional<LockedQrOrder> lockedOpt = orderPaymentPort.tryLockOverdueQrOrderAndVariants(orderId);
        if (lockedOpt.isEmpty()) {
            return false;
        }

        LockedQrOrder locked = lockedOpt.get();
        Instant dbNow = paymentClock.now();
        if (!PAYMENT_METHOD_QR.equals(locked.paymentMethod())
            || !ORDER_STATUS_PENDING.equals(locked.status())
            || locked.holdUntil() == null
            || locked.holdUntil().isAfter(dbNow)) {
            return false;
        }

        List<BankTransaction> txs = bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(orderId);
        List<BankTransaction> toUpdate = upgradeNoneVerifiedToPendingRefund(txs);
        if (!toUpdate.isEmpty()) {
            bankTransactionRepository.saveAll(toUpdate);
        }

        orderPaymentPort.expireQrOrder(orderId, dbNow, actorId, EXPIRE_REASON);
        return true;
    }

    private VerifyQrOrderResponse handleExpiredLatePayment(
        LockedQrOrder order,
        Long adminId,
        Instant dbNow,
        List<BankTransaction> existingVerifiedTxs,
        List<BankTransaction> selectedTxs,
        List<BankTransaction> allVerified
    ) {
        orderPaymentPort.expireQrOrder(order.id(), dbNow, adminId, EXPIRE_REASON);

        List<BankTransaction> mutated = new ArrayList<>(upgradeNoneVerifiedToPendingRefund(existingVerifiedTxs));
        String lateNote = "Tiền về sau khi đơn " + order.orderCode() + " hết hạn giữ — chờ hoàn thủ công";
        for (BankTransaction tx : selectedTxs) {
            linkVerifiedTransaction(tx, order.id(), adminId, dbNow);
            tx.setRefundStatus(RefundStatus.PENDING);
            tx.setRefundAmount(tx.getAmount());
            tx.setNote(appendNote(tx.getNote(), lateNote));
            mutated.add(tx);
        }
        saveAllAndFlushTranslating(mutated);

        return buildVerifyResponse(
            VerifyQrOutcome.EXPIRED_LATE_PAYMENT,
            "Đơn đã quá hạn giữ hàng 30 phút; đã hủy đơn và đưa toàn bộ tiền đã khớp vào chờ hoàn thủ công.",
            order,
            ORDER_STATUS_CANCELLED,
            PAYMENT_STATUS_EXPIRED,
            computeNetMatched(allVerified),
            0L,
            0L,
            allVerified
        );
    }

    private VerifyQrOrderResponse handleLatePaymentForFixedOrder(
        LockedQrOrder order,
        Long adminId,
        Instant dbNow,
        List<BankTransaction> selectedTxs,
        List<BankTransaction> allVerified,
        VerifyQrOutcome outcome,
        String txNote,
        String message,
        long overpaidAmount
    ) {
        for (BankTransaction tx : selectedTxs) {
            linkVerifiedTransaction(tx, order.id(), adminId, dbNow);
            tx.setRefundStatus(RefundStatus.PENDING);
            tx.setRefundAmount(tx.getAmount());
            tx.setNote(appendNote(tx.getNote(), txNote));
        }
        saveAllAndFlushTranslating(selectedTxs);

        return buildVerifyResponse(
            outcome,
            message,
            order,
            order.status(),
            order.paymentStatus(),
            computeNetMatched(allVerified),
            0L,
            overpaidAmount,
            allVerified
        );
    }

    private VerifyQrOrderResponse handleActivePendingOrder(
        LockedQrOrder order,
        Long adminId,
        Instant dbNow,
        List<BankTransaction> selectedTxs,
        List<BankTransaction> allVerified
    ) {
        for (BankTransaction tx : selectedTxs) {
            linkVerifiedTransaction(tx, order.id(), adminId, dbNow);
        }

        long netMatched = computeNetMatched(allVerified);
        if (netMatched < order.totalDue()) {
            orderPaymentPort.markReviewRequired(order.id());
            saveAllAndFlushTranslating(selectedTxs);
            long missing = order.totalDue() - netMatched;
            return buildVerifyResponse(
                VerifyQrOutcome.UNDERPAID_REVIEW_REQUIRED,
                "Đã khớp giao dịch nhưng tổng tiền còn thiếu " + missing + " đ; đơn chuyển sang REVIEW_REQUIRED.",
                order,
                ORDER_STATUS_PENDING,
                PAYMENT_STATUS_REVIEW_REQUIRED,
                netMatched,
                missing,
                0L,
                allVerified
            );
        }

        long excess = netMatched - order.totalDue();
        if (excess > 0) {
            long remaining = excess;
            String overpayNote = "Khách chuyển thừa " + excess + " đ — chờ hoàn thủ công";
            for (int i = selectedTxs.size() - 1; i >= 0 && remaining > 0; i--) {
                BankTransaction tx = selectedTxs.get(i);
                long available = tx.getAmount() - tx.getRefundAmount();
                long alloc = Math.min(remaining, available);
                if (alloc > 0) {
                    tx.setRefundStatus(RefundStatus.PENDING);
                    tx.setRefundAmount(tx.getRefundAmount() + alloc);
                    tx.setNote(appendNote(tx.getNote(), overpayNote));
                    remaining -= alloc;
                }
            }
        }

        saveAllAndFlushTranslating(selectedTxs);
        String confirmReason = excess > 0
            ? "Đối chiếu thanh toán QR thành công (chuyển thừa " + excess + " đ chờ hoàn)"
            : "Đối chiếu thanh toán QR thành công";
        orderPaymentPort.confirmQrOrderPaid(order.id(), dbNow, adminId, confirmReason);

        return buildVerifyResponse(
            VerifyQrOutcome.CONFIRMED,
            excess > 0
                ? "Xác nhận đơn đã thanh toán; phần chuyển thừa " + excess + " đ đã đưa vào chờ hoàn thủ công."
                : "Xác nhận đơn hàng đã thanh toán thành công.",
            order,
            ORDER_STATUS_CONFIRMED,
            PAYMENT_STATUS_PAID,
            order.totalDue(),
            0L,
            excess,
            allVerified
        );
    }

    private void validateUnmatchedRefundGuard(
        BankTransaction tx,
        RefundStatus targetStatus,
        long requestedRefundAmount
    ) {
        if (tx.getRefundStatus() == RefundStatus.PENDING && requestedRefundAmount < tx.getRefundAmount()) {
            throw new AppException(PaymentErrorCode.REFUND_AMOUNT_INSUFFICIENT);
        }
        if (targetStatus == RefundStatus.REFUNDED && requestedRefundAmount < tx.getAmount()) {
            throw new AppException(PaymentErrorCode.REFUND_AMOUNT_INSUFFICIENT);
        }
    }

    private void validateOrderRefundGuard(
        LockedQrOrder order,
        List<BankTransaction> orderTxs,
        BankTransaction targetTx,
        RefundStatus targetStatus,
        long requestedRefundAmount
    ) {
        String status = order.status();
        if (ORDER_STATUS_PENDING.equals(status)) {
            throw new AppException(PaymentErrorCode.ORDER_PENDING_REFUND_FORBIDDEN);
        }
        if (ORDER_STATUS_CANCELLED.equals(status)) {
            if (requestedRefundAmount < targetTx.getAmount()) {
                throw new AppException(PaymentErrorCode.REFUND_AMOUNT_INSUFFICIENT);
            }
            return;
        }
        if (ORDER_STATUS_RETURNED.equals(status)) {
            if (targetTx.getRefundStatus() == RefundStatus.PENDING && requestedRefundAmount < targetTx.getRefundAmount()) {
                throw new AppException(PaymentErrorCode.REFUND_AMOUNT_INSUFFICIENT);
            }
            return;
        }
        if (ORDER_STATUS_CONFIRMED.equals(status)
            || ORDER_STATUS_SHIPPING.equals(status)
            || ORDER_STATUS_DELIVERED.equals(status)
            || ORDER_STATUS_RETURNING.equals(status)) {
            long totalReceived = 0L;
            long otherRefunds = 0L;
            for (BankTransaction candidate : orderTxs) {
                if (candidate.getStatus() != BankTransactionStatus.VERIFIED) {
                    continue;
                }
                totalReceived += candidate.getAmount();
                if (!targetTx.getId().equals(candidate.getId())) {
                    otherRefunds += candidate.getRefundAmount();
                }
            }
            long remainingExcess = totalReceived - order.totalDue() - otherRefunds;
            long projectedNet = totalReceived - otherRefunds - requestedRefundAmount;
            if (projectedNet < order.totalDue()) {
                throw new AppException(PaymentErrorCode.REFUND_EXCEEDS_OVERPAYMENT);
            }
            if (targetTx.getRefundStatus() == RefundStatus.PENDING && requestedRefundAmount < targetTx.getRefundAmount()) {
                throw new AppException(PaymentErrorCode.REFUND_AMOUNT_INSUFFICIENT);
            }
            if (targetStatus == RefundStatus.REFUNDED) {
                long requiredRefund = Math.min(targetTx.getAmount(), Math.max(0L, remainingExcess));
                if (requestedRefundAmount < requiredRefund) {
                    throw new AppException(PaymentErrorCode.REFUND_AMOUNT_INSUFFICIENT);
                }
            }
        }
    }

    private BankTransaction saveAndFlushTranslating(BankTransaction tx) {
        try {
            return bankTransactionRepository.saveAndFlush(tx);
        } catch (DataAccessException ex) {
            throw PaymentDbExceptions.translate(ex);
        }
    }

    private void saveAllAndFlushTranslating(List<BankTransaction> transactions) {
        try {
            bankTransactionRepository.saveAllAndFlush(transactions);
        } catch (DataAccessException ex) {
            throw PaymentDbExceptions.translate(ex);
        }
    }

    private List<BankTransaction> upgradeNoneVerifiedToPendingRefund(List<BankTransaction> transactions) {
        List<BankTransaction> updated = new ArrayList<>();
        for (BankTransaction tx : transactions) {
            if (tx.getStatus() == BankTransactionStatus.VERIFIED && tx.getRefundStatus() == RefundStatus.NONE) {
                tx.setRefundStatus(RefundStatus.PENDING);
                tx.setRefundAmount(tx.getAmount());
                tx.setNote(appendNote(tx.getNote(), EXPIRED_TX_NOTE));
                updated.add(tx);
            }
        }
        return updated;
    }

    private VerifyQrOrderResponse buildVerifyResponse(
        VerifyQrOutcome outcome,
        String message,
        LockedQrOrder order,
        String orderStatus,
        String paymentStatus,
        long netMatchedAmount,
        long missingAmount,
        long overpaidAmount,
        List<BankTransaction> allVerified
    ) {
        long received = 0L;
        long refundPending = 0L;
        long refunded = 0L;
        for (BankTransaction tx : allVerified) {
            received += tx.getAmount();
            if (tx.getRefundStatus() == RefundStatus.PENDING) {
                refundPending += tx.getRefundAmount();
            } else if (tx.getRefundStatus() == RefundStatus.REFUNDED) {
                refunded += tx.getRefundAmount();
            }
        }
        OrderMoneyResponse money = new OrderMoneyResponse(order.totalDue(), received, refundPending, refunded, 0L);

        List<BankTransactionResponse> matchedResponses = allVerified.stream()
            .sorted(DISPLAY_TX_ORDER)
            .map(BankTransactionResponse::fromEntity)
            .toList();

        return new VerifyQrOrderResponse(
            outcome,
            message,
            order.id(),
            order.orderCode(),
            orderStatus,
            paymentStatus,
            order.totalDue(),
            netMatchedAmount,
            missingAmount,
            overpaidAmount,
            money,
            matchedResponses
        );
    }

    private List<Long> extractUniqueTransactionIds(VerifyQrOrderRequest request) {
        if (request == null || request.transactionIds() == null || request.transactionIds().isEmpty()) {
            throw new AppException(PaymentErrorCode.NO_TX_SELECTED);
        }
        Set<Long> uniqueIds = new LinkedHashSet<>();
        for (Long txId : request.transactionIds()) {
            if (txId == null) {
                throw new AppException(PaymentErrorCode.INVALID_PARAMETER);
            }
            uniqueIds.add(txId);
        }
        return List.copyOf(uniqueIds);
    }

    private BankInfoResponse toBankInfo(Long amountVnd, String transferCode, boolean qrVisible) {
        VietQrService.VietQrData vietQr = vietQrService.buildForTransfer(
            paymentProperties.vietqrBankBin(),
            paymentProperties.accountNumber(),
            paymentProperties.accountHolder(),
            paymentProperties.vietqrTemplate(),
            amountVnd,
            transferCode,
            qrVisible
        );
        return new BankInfoResponse(
            paymentProperties.bankName(),
            paymentProperties.accountNumber(),
            paymentProperties.receivingAccount(),
            paymentProperties.accountHolder(),
            paymentProperties.supportPhone(),
            vietQr.bankBin(),
            vietQr.template(),
            vietQr.imageUrl(),
            vietQr.payload()
        );
    }

    private static void linkVerifiedTransaction(BankTransaction tx, Long orderId, Long adminId, Instant dbNow) {
        tx.setOrderId(orderId);
        tx.setStatus(BankTransactionStatus.VERIFIED);
        tx.setVerifiedBy(adminId);
        tx.setVerifiedAt(dbNow);
    }

    private static long computeNetMatched(List<BankTransaction> verifiedTransactions) {
        long sum = 0L;
        for (BankTransaction tx : verifiedTransactions) {
            sum += tx.getAmount() - tx.getRefundAmount();
        }
        return sum;
    }

    private static boolean isPaidOrFulfillmentStatus(String status) {
        return ORDER_STATUS_CONFIRMED.equals(status)
            || ORDER_STATUS_SHIPPING.equals(status)
            || ORDER_STATUS_DELIVERED.equals(status)
            || ORDER_STATUS_RETURNING.equals(status)
            || ORDER_STATUS_RETURNED.equals(status);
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
