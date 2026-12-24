package com.laptopstore.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.time.Instant;

@Entity
@Table(name = "stock_movements")
public class StockMovement {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", nullable = false, length = 16)
    private StockMovementKind kind;

    @Column(name = "delta", nullable = false)
    private Integer delta;

    @Column(name = "damaged_qty", nullable = false)
    private Integer damagedQty = 0;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(name = "reference_code", length = 40)
    private String referenceCode;

    @Column(name = "unit_cost")
    private Long unitCost;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "reason")
    private String reason;

    @Column(name = "actor_id", nullable = false)
    private Long actorId;

    @Generated(event = EventType.INSERT)
    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    protected StockMovement() {
    }

    public static StockMovement importMovement(
        Long variantId,
        int quantity,
        Long supplierId,
        String referenceCode,
        Long unitCost,
        String reason,
        Long actorId
    ) {
        StockMovement m = new StockMovement();
        m.variantId = variantId;
        m.kind = StockMovementKind.IMPORT;
        m.delta = quantity;
        m.damagedQty = 0;
        m.supplierId = supplierId;
        m.referenceCode = referenceCode;
        m.unitCost = unitCost;
        m.orderId = null;
        m.reason = reason;
        m.actorId = actorId;
        return m;
    }

    public static StockMovement exportMovement(Long variantId, int quantity, Long orderId, String reason, Long actorId) {
        StockMovement m = new StockMovement();
        m.variantId = variantId;
        m.kind = StockMovementKind.EXPORT;
        m.delta = -quantity;
        m.damagedQty = 0;
        m.orderId = orderId;
        m.reason = reason;
        m.actorId = actorId;
        return m;
    }

    public static StockMovement returnMovement(
        Long variantId,
        int goodQty,
        int damagedQty,
        Long orderId,
        String reason,
        Long actorId
    ) {
        StockMovement m = new StockMovement();
        m.variantId = variantId;
        m.kind = StockMovementKind.RETURN;
        m.delta = goodQty;
        m.damagedQty = damagedQty;
        m.orderId = orderId;
        m.reason = reason;
        m.actorId = actorId;
        return m;
    }

    public static StockMovement adjustmentMovement(Long variantId, int delta, String reason, Long actorId) {
        StockMovement m = new StockMovement();
        m.variantId = variantId;
        m.kind = StockMovementKind.ADJUSTMENT;
        m.delta = delta;
        m.damagedQty = 0;
        m.orderId = null;
        m.reason = reason;
        m.actorId = actorId;
        return m;
    }

    public Long getId() {
        return id;
    }

    public Long getVariantId() {
        return variantId;
    }

    public StockMovementKind getKind() {
        return kind;
    }

    public Integer getDelta() {
        return delta;
    }

    public Integer getDamagedQty() {
        return damagedQty;
    }

    public Long getSupplierId() {
        return supplierId;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public Long getUnitCost() {
        return unitCost;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getReason() {
        return reason;
    }

    public Long getActorId() {
        return actorId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
