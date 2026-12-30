package com.laptopstore.inventory.repository;

import com.laptopstore.inventory.entity.StockMovement;
import com.laptopstore.inventory.entity.StockMovementKind;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {
    List<StockMovement> findByKindAndReferenceCodeOrderByVariantIdAsc(StockMovementKind kind, String referenceCode);

    List<StockMovement> findByOrderIdAndKindOrderByVariantIdAsc(Long orderId, StockMovementKind kind);

    Optional<StockMovement> findByOrderIdAndVariantIdAndKind(Long orderId, Long variantId, StockMovementKind kind);

    boolean existsByOrderIdAndVariantIdAndKind(Long orderId, Long variantId, StockMovementKind kind);
}
