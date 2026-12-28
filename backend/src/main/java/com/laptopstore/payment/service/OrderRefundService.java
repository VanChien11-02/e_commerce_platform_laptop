package com.laptopstore.payment.service;

import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import com.laptopstore.payment.exception.PaymentDbExceptions;
import com.laptopstore.payment.port.OrderRefundHook;
import com.laptopstore.payment.repository.BankTransactionRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderRefundService implements OrderRefundHook {

    private static final String NOTE_SEPARATOR = " · ";

    private final BankTransactionRepository bankTransactionRepository;

    public OrderRefundService(BankTransactionRepository bankTransactionRepository) {
        this.bankTransactionRepository = bankTransactionRepository;
    }

    @Override
    @Transactional
    public int markOrderTransactionsPendingRefund(Long orderId, String reason) {
        List<BankTransaction> transactions = bankTransactionRepository.findAllByOrderIdOrderByIdAscForUpdate(orderId);
        List<BankTransaction> updated = new ArrayList<>();
        for (BankTransaction tx : transactions) {
            if (tx.getStatus() == BankTransactionStatus.VERIFIED && tx.getRefundStatus() != RefundStatus.REFUNDED) {
                tx.setRefundStatus(RefundStatus.PENDING);
                tx.setRefundAmount(tx.getAmount());
                tx.setNote(appendNote(tx.getNote(), reason));
                updated.add(tx);
            }
        }
        if (!updated.isEmpty()) {
            try {
                bankTransactionRepository.saveAllAndFlush(updated);
            } catch (DataAccessException ex) {
                throw PaymentDbExceptions.translate(ex);
            }
        }
        return updated.size();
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
