package com.laptopstore.payment.repository;

import com.laptopstore.payment.entity.BankTransaction;
import com.laptopstore.payment.entity.BankTransactionStatus;
import com.laptopstore.payment.entity.RefundStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, Long> {

    boolean existsByReceivingAccountAndBankReference(String receivingAccount, String bankReference);

    boolean existsByRefundReference(String refundReference);

    @Query("SELECT new com.laptopstore.payment.repository.BankTransactionOrderRef(t.id, t.orderId) FROM BankTransaction t WHERE t.id = :id")
    Optional<BankTransactionOrderRef> findOrderRefById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM BankTransaction t WHERE t.id IN :ids ORDER BY t.id ASC")
    List<BankTransaction> findAllByIdInOrderByIdAscForUpdate(@Param("ids") Collection<Long> ids);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM BankTransaction t WHERE t.orderId = :orderId ORDER BY t.id ASC")
    List<BankTransaction> findAllByOrderIdOrderByIdAscForUpdate(@Param("orderId") Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM BankTransaction t WHERE t.id = :id")
    Optional<BankTransaction> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM BankTransaction t WHERE t.id IN :ids OR t.orderId = :orderId ORDER BY t.id ASC")
    List<BankTransaction> findAllByIdsOrOrderIdOrderByIdAscForUpdate(
        @Param("ids") Collection<Long> ids,
        @Param("orderId") Long orderId
    );

    List<BankTransaction> findByOrderIdOrderByCreditedAtDescIdDesc(Long orderId);

    @Query("""
        SELECT t FROM BankTransaction t
        WHERE (:status IS NULL OR t.status = :status)
          AND (:refundStatus IS NULL OR t.refundStatus = :refundStatus)
          AND (:orderId IS NULL OR t.orderId = :orderId)
          AND (:keywordPattern = ''
               OR LOWER(t.bankReference) LIKE :keywordPattern
               OR LOWER(t.transferNote) LIKE :keywordPattern
               OR LOWER(COALESCE(t.note, '')) LIKE :keywordPattern
               OR LOWER(COALESCE(t.refundReference, '')) LIKE :keywordPattern)
        ORDER BY t.creditedAt DESC, t.id DESC
        """)
    List<BankTransaction> searchByPattern(
        @Param("status") BankTransactionStatus status,
        @Param("refundStatus") RefundStatus refundStatus,
        @Param("orderId") Long orderId,
        @Param("keywordPattern") String keywordPattern
    );

    default List<BankTransaction> search(
        BankTransactionStatus status,
        RefundStatus refundStatus,
        Long orderId,
        String keyword
    ) {
        String trimmed = keyword == null ? "" : keyword.trim();
        String pattern = trimmed.isEmpty() ? "" : "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
        return searchByPattern(status, refundStatus, orderId, pattern);
    }
}
