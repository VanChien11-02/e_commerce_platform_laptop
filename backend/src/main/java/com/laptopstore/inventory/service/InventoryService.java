package com.laptopstore.inventory.service;

import com.laptopstore.catalog.dto.SkuInventoryRow;
import com.laptopstore.catalog.exception.CatalogErrorCode;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.dto.AdjustStockRequest;
import com.laptopstore.inventory.dto.ImportBatchLineRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.inventory.dto.ImportStockBatchResponse;
import com.laptopstore.inventory.dto.InventorySkuResponse;
import com.laptopstore.inventory.dto.ReturnStockLine;
import com.laptopstore.inventory.dto.SaveSupplierRequest;
import com.laptopstore.inventory.dto.StockMovementResponse;
import com.laptopstore.inventory.dto.SupplierResponse;
import com.laptopstore.inventory.entity.StockMovement;
import com.laptopstore.inventory.entity.StockMovementKind;
import com.laptopstore.inventory.entity.Supplier;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.inventory.repository.InventoryReadRepository;
import com.laptopstore.inventory.repository.StockMovementRepository;
import com.laptopstore.inventory.repository.SupplierRepository;
import com.laptopstore.order.exception.OrderErrorCode;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

@Service
public class InventoryService {
    private final SupplierRepository supplierRepo;
    private final StockMovementRepository movementRepo;
    private final InventoryReadRepository readRepo;
    private final CatalogReadRepository catalogReadRepo;

    private record LineSpec(int quantity, long unitCost) {}

    public InventoryService(
        SupplierRepository supplierRepo,
        StockMovementRepository movementRepo,
        InventoryReadRepository readRepo,
        CatalogReadRepository catalogReadRepo
    ) {
        this.supplierRepo = supplierRepo;
        this.movementRepo = movementRepo;
        this.readRepo = readRepo;
        this.catalogReadRepo = catalogReadRepo;
    }

    @Transactional(readOnly = true)
    public List<SupplierResponse> listSuppliers() {
        return supplierRepo.findAll(Sort.by(Sort.Direction.ASC, "name")).stream()
            .map(this::toSupplierDto)
            .toList();
    }

    @Transactional
    public SupplierResponse createSupplier(SaveSupplierRequest req) {
        String code = normalizeCode(req.code());
        if (supplierRepo.existsByCode(code)) {
            throw InventoryErrorCode.SUPPLIER_CODE_EXISTS.forField("code");
        }
        Supplier saved = saveSupplierMappingConflict(new Supplier(
            code,
            req.name().trim(),
            cleanOptional(req.phone()),
            cleanOptional(req.email()),
            cleanOptional(req.address()),
            req.active()
        ));
        return toSupplierDto(saved);
    }

    @Transactional
    public SupplierResponse updateSupplier(Long id, SaveSupplierRequest req) {
        Supplier existing = supplierRepo.findById(id)
            .orElseThrow(() -> new AppException(InventoryErrorCode.SUPPLIER_NOT_FOUND));
        String code = normalizeCode(req.code());
        if (supplierRepo.existsByCodeAndIdNot(code, id)) {
            throw InventoryErrorCode.SUPPLIER_CODE_EXISTS.forField("code");
        }
        existing.setCode(code);
        existing.setName(req.name().trim());
        existing.setPhone(cleanOptional(req.phone()));
        existing.setEmail(cleanOptional(req.email()));
        existing.setAddress(cleanOptional(req.address()));
        existing.setActive(req.active());
        saveSupplierMappingConflict(existing);
        return toSupplierDto(existing);
    }

    @Transactional
    public SupplierResponse setSupplierActive(Long id, boolean active) {
        return readRepo.updateSupplierActive(id, active)
            .orElseThrow(() -> new AppException(InventoryErrorCode.SUPPLIER_NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public List<InventorySkuResponse> listInventory() {
        return readRepo.listInventorySkus();
    }

    @Transactional(readOnly = true)
    public List<StockMovementResponse> listMovements(Long variantId, StockMovementKind kind, String refCode) {
        String normalized = cleanOptional(refCode);
        if (normalized != null) {
            normalized = normalized.toUpperCase(Locale.ROOT);
        }
        return readRepo.listMovements(variantId, kind, normalized);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ImportStockBatchResponse importStockBatch(Long actorId, ImportStockBatchRequest req) {
        String refCode = normalizeCode(req.referenceCode());
        String note = cleanOptional(req.note());
        Map<Long, LineSpec> merged = mergeImportLines(req.lines());

        // Chặn 2 request đồng thời cùng mã lô khác tập SKU.
        readRepo.acquireBatchAdvisoryLock(refCode);

        // Kiểm replay TRƯỚC khi kiểm supplier.active.
        List<StockMovement> existing = movementRepo.findByKindAndReferenceCodeOrderByVariantIdAsc(StockMovementKind.IMPORT, refCode);
        if (!existing.isEmpty()) {
            verifyReplayMatches(existing, req.supplierId(), note, merged);
            List<Long> ids = existing.stream().map(StockMovement::getId).toList();
            return new ImportStockBatchResponse(refCode, req.supplierId(), true, readRepo.findMovementResponsesByIds(ids));
        }

        Supplier supplier = supplierRepo.findById(req.supplierId())
            .filter(Supplier::isActive)
            .orElseThrow(() -> InventoryErrorCode.INVALID_SUPPLIER.forField("supplierId"));

        List<Long> lockedIds = readRepo.lockVariantsForUpdateAscending(merged.keySet());
        if (lockedIds.size() != merged.size()) {
            throw new AppException(InventoryErrorCode.INVALID_VARIANT);
        }

        List<StockMovement> toSave = new ArrayList<>();
        for (Map.Entry<Long, LineSpec> entry : merged.entrySet()) {
            toSave.add(StockMovement.importMovement(
                entry.getKey(),
                entry.getValue().quantity(),
                supplier.getId(),
                refCode,
                entry.getValue().unitCost(),
                note,
                actorId
            ));
        }
        List<StockMovement> saved = movementRepo.saveAll(toSave);
        movementRepo.flush();
        List<Long> savedIds = saved.stream().map(StockMovement::getId).toList();
        return new ImportStockBatchResponse(refCode, supplier.getId(), false, readRepo.findMovementResponsesByIds(savedIds));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockMovementResponse adjustStock(Long actorId, AdjustStockRequest req) {
        if (req.delta() == 0) {
            throw InventoryErrorCode.ZERO_DELTA.forField("delta");
        }
        String reason = req.reason().trim();
        if (reason.isEmpty()) {
            throw InventoryErrorCode.REASON_REQUIRED.forField("reason");
        }
        if (!catalogReadRepo.lockVariantForUpdate(req.variantId())) {
            throw new AppException(CatalogErrorCode.CATALOG_NOT_FOUND);
        }
        SkuInventoryRow inv = catalogReadRepo.getInventoryByVariantIds(List.of(req.variantId())).get(req.variantId());
        long onHand = inv == null ? 0L : inv.onHand();
        long totalHeld = inv == null ? 0L : (inv.temporaryQty() + inv.confirmedQty());
        long nextOnHand = onHand + (long) req.delta();
        if (req.delta() < 0 && nextOnHand < totalHeld) {
            throw InventoryErrorCode.BELOW_HELD_STOCK.forField("delta");
        }
        StockMovement saved = movementRepo.saveAndFlush(
            StockMovement.adjustmentMovement(req.variantId(), req.delta(), reason, actorId)
        );
        return readRepo.findMovementResponsesByIds(List.of(saved.getId())).get(0);
    }

    /**
     * Khóa các dòng SKU theo ID tăng dần.
     * Lưu ý cho TV2/TV3/TV4: với đơn đã tồn tại, BẮT BUỘC khóa {@code orders} trước (rồi {@code voucher} nếu có),
     * sau đó mới khóa {@code product_variants} (ID tăng dần) và cuối cùng {@code bank_transactions}.
     * Với checkout tạo đơn mới: khóa {@code voucher} (nếu có), rồi {@code product_variants} tăng dần bằng {@code FOR UPDATE},
     * sau đó mới {@code INSERT order_items}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockVariants(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            throw new AppException(InventoryErrorCode.INVALID_STOCK_REQUEST);
        }
        TreeSet<Long> sorted = new TreeSet<>();
        for (Long id : variantIds) {
            if (id == null) {
                throw new AppException(InventoryErrorCode.INVALID_STOCK_REQUEST);
            }
            sorted.add(id);
        }
        List<Long> locked = readRepo.lockVariantsForUpdateAscending(sorted);
        if (locked.size() != sorted.size()) {
            throw new AppException(InventoryErrorCode.INVALID_VARIANT);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireStock(Map<Long, Integer> variantQuantities) {
        TreeMap<Long, Integer> sorted = validatePositiveQtyMap(variantQuantities, InventoryErrorCode.INVALID_STOCK_REQUEST);
        Long[] ids = sorted.keySet().toArray(Long[]::new);
        Integer[] qtys = sorted.values().toArray(Integer[]::new);

        // Khóa product_variants theo thứ tự ID tăng dần và kiểm tra từng SKU trước khi gọi hàm SQL
        // để giữ chi tiết SKU trong fieldErrors mà không truy vấn tiếp trên transaction đã bị PostgreSQL đánh dấu lỗi.
        Map<Long, InventoryReadRepository.VariantLockState> lockedStates = readRepo.lockVariantStatesAscending(sorted.keySet());
        Map<Long, SkuInventoryRow> invMap = catalogReadRepo.getInventoryByVariantIds(sorted.keySet());

        Map<String, String> lackingFields = new LinkedHashMap<>();
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            Long variantId = entry.getKey();
            int needed = entry.getValue();
            InventoryReadRepository.VariantLockState state = lockedStates.get(variantId);
            if (state == null) {
                lackingFields.put("SKU#" + variantId, "SKU không tồn tại.");
                continue;
            }
            if (!state.variantActive() || !state.productActive()) {
                lackingFields.put(state.sku(), "Sản phẩm đã ngừng bán.");
                continue;
            }
            SkuInventoryRow inv = invMap.get(variantId);
            long available = inv == null ? 0L : inv.availableQty();
            if (available < needed) {
                lackingFields.put(state.sku(), "Cần " + needed + ", còn bán " + available + ".");
            }
        }
        if (!lackingFields.isEmpty()) {
            throw new AppException(InventoryErrorCode.STOCK_UNAVAILABLE, lackingFields);
        }

        try {
            readRepo.callRequireStock(ids, qtys);
        } catch (DataAccessException ex) {
            String msg = NestedExceptionUtils.getMostSpecificCause(ex).getMessage();
            if (msg != null && msg.contains("STOCK_UNAVAILABLE")) {
                throw new AppException(InventoryErrorCode.STOCK_UNAVAILABLE, ex);
            }
            if (msg != null && msg.contains("INVALID_STOCK_REQUEST")) {
                throw new AppException(InventoryErrorCode.INVALID_STOCK_REQUEST, ex);
            }
            throw ex;
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void exportStock(Long orderId, Map<Long, Integer> variantQuantities, Long actorId) {
        if (orderId == null || actorId == null) {
            throw new AppException(InventoryErrorCode.INVALID_EXPORT_REQUEST);
        }
        TreeMap<Long, Integer> sorted = validatePositiveQtyMap(variantQuantities, InventoryErrorCode.INVALID_EXPORT_REQUEST);

        // 1. Khóa đơn hàng TRƯỚC (thống nhất với TV3/TV4 theo THIET-KE-DATABASE.md, chống AB-BA deadlock 40P01)
        String status = readRepo.lockOrderAndGetStatus(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));

        // 2. Sau đó khóa variant tăng dần
        lockVariants(sorted.keySet());

        // 3. Kiểm tra đã export trước khi kiểm CONFIRMED để retry luôn trả 409 EXPORT_ALREADY_RECORDED
        for (Long variantId : sorted.keySet()) {
            if (movementRepo.existsByOrderIdAndVariantIdAndKind(orderId, variantId, StockMovementKind.EXPORT)) {
                throw new AppException(InventoryErrorCode.EXPORT_ALREADY_RECORDED);
            }
        }

        // 4. Kiểm trạng thái đơn = CONFIRMED
        if (!"CONFIRMED".equals(status)) {
            throw new AppException(InventoryErrorCode.ORDER_NOT_CONFIRMED);
        }

        // 5. Đối chiếu chính xác toàn bộ order_items (không giao từng phần)
        Map<Long, Integer> orderItems = readRepo.getOrderItemsByOrderId(orderId);
        if (!orderItems.equals(sorted)) {
            throw new AppException(InventoryErrorCode.EXPORT_ORDER_ITEMS_MISMATCH);
        }

        // 6. Kiểm tồn vật lý đủ (tránh tồn âm)
        Map<Long, SkuInventoryRow> invMap = catalogReadRepo.getInventoryByVariantIds(sorted.keySet());
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            SkuInventoryRow inv = invMap.get(entry.getKey());
            long onHand = inv == null ? 0L : inv.onHand();
            if (onHand < entry.getValue()) {
                throw new AppException(InventoryErrorCode.INSUFFICIENT_ON_HAND);
            }
        }

        // 7. Ghi EXPORT
        List<StockMovement> rows = new ArrayList<>();
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            rows.add(StockMovement.exportMovement(entry.getKey(), entry.getValue(), orderId, "Xuất kho bàn giao đơn #" + orderId, actorId));
        }
        movementRepo.saveAllAndFlush(rows);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void returnStock(Long orderId, List<ReturnStockLine> lines, Long actorId) {
        if (orderId == null || actorId == null || lines == null || lines.isEmpty()) {
            throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
        }
        Map<Long, ReturnStockLine> byVariant = new TreeMap<>();
        for (ReturnStockLine line : lines) {
            if (line == null || line.variantId() == null) {
                throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
            }
            if (line.goodQty() < 0 || line.damagedQty() < 0 || (long) line.goodQty() + (long) line.damagedQty() <= 0) {
                throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
            }
            if (line.damagedQty() > 0 && cleanOptional(line.reason()) == null) {
                throw InventoryErrorCode.REASON_REQUIRED.forField("reason");
            }
            if (byVariant.put(line.variantId(), line) != null) {
                throw new AppException(InventoryErrorCode.INVALID_RETURN_REQUEST);
            }
        }

        // 1. Khóa đơn hàng TRƯỚC (thống nhất orders -> product_variants tăng dần)
        String status = readRepo.lockOrderAndGetStatus(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));

        // 2. Khóa các SKU theo ID tăng dần
        lockVariants(byVariant.keySet());

        // 3. Chặn lặp trước khi kiểm trạng thái để retry sau khi đơn đã RETURNED vẫn trả mã rõ nghĩa
        for (Long variantId : byVariant.keySet()) {
            if (movementRepo.existsByOrderIdAndVariantIdAndKind(orderId, variantId, StockMovementKind.RETURN)) {
                throw new AppException(InventoryErrorCode.RETURN_ALREADY_RECORDED);
            }
        }

        // 4. Bắt buộc đơn đang ở trạng thái RETURNING
        if (!"RETURNING".equals(status)) {
            throw new AppException(InventoryErrorCode.ORDER_NOT_RETURNING);
        }

        // 5. Đọc toàn bộ dòng đã EXPORT và đối chiếu đủ cả tập variantId
        List<StockMovement> exportedRows = movementRepo.findByOrderIdAndKindOrderByVariantIdAsc(orderId, StockMovementKind.EXPORT);
        Map<Long, Long> exportedQtyByVariant = new TreeMap<>();
        for (StockMovement m : exportedRows) {
            exportedQtyByVariant.put(m.getVariantId(), -((long) m.getDelta()));
        }
        if (!exportedQtyByVariant.keySet().equals(byVariant.keySet())) {
            throw new AppException(InventoryErrorCode.RETURN_ORDER_ITEMS_MISMATCH);
        }

        // 6. Tổng số máy hoàn (đạt + lỗi) phải BẰNG CHÍNH XÁC số lượng đã xuất
        List<StockMovement> toSave = new ArrayList<>();
        for (ReturnStockLine line : byVariant.values().stream().sorted(Comparator.comparing(ReturnStockLine::variantId)).toList()) {
            long exportedQty = exportedQtyByVariant.get(line.variantId());
            if ((long) line.goodQty() + (long) line.damagedQty() != exportedQty) {
                throw new AppException(InventoryErrorCode.RETURN_QUANTITY_MISMATCH);
            }
            toSave.add(StockMovement.returnMovement(
                line.variantId(),
                line.goodQty(),
                line.damagedQty(),
                orderId,
                cleanOptional(line.reason()),
                actorId
            ));
        }
        movementRepo.saveAllAndFlush(toSave);
    }

    private Supplier saveSupplierMappingConflict(Supplier supplier) {
        try {
            return supplierRepo.saveAndFlush(supplier);
        } catch (DataIntegrityViolationException ex) {
            Throwable cause = ex.getCause();
            while (cause != null) {
                if (cause instanceof ConstraintViolationException cve
                        && "23505".equals(cve.getSQLState())
                        && "suppliers_code_key".equals(cve.getConstraintName())) {
                    throw InventoryErrorCode.SUPPLIER_CODE_EXISTS.forField("code");
                }
                cause = cause.getCause();
            }
            throw ex;
        }
    }

    private Map<Long, LineSpec> mergeImportLines(List<ImportBatchLineRequest> lines) {
        Map<Long, LineSpec> merged = new TreeMap<>();
        for (ImportBatchLineRequest line : lines) {
            if (line == null || line.variantId() == null || line.quantity() == null || line.unitCost() == null
                || line.quantity() <= 0 || line.unitCost() <= 0) {
                throw new AppException(InventoryErrorCode.INVALID_IMPORT_LINE);
            }
            LineSpec prev = merged.get(line.variantId());
            if (prev != null) {
                if (prev.unitCost() != line.unitCost()) {
                    throw new AppException(InventoryErrorCode.INVALID_IMPORT_LINE);
                }
                try {
                    int totalQty = Math.addExact(prev.quantity(), line.quantity());
                    merged.put(line.variantId(), new LineSpec(totalQty, prev.unitCost()));
                } catch (ArithmeticException ex) {
                    throw new AppException(InventoryErrorCode.INVALID_IMPORT_LINE, ex);
                }
            } else {
                merged.put(line.variantId(), new LineSpec(line.quantity(), line.unitCost()));
            }
        }
        if (merged.isEmpty()) {
            throw new AppException(InventoryErrorCode.EMPTY_BATCH);
        }
        return merged;
    }

    private void verifyReplayMatches(List<StockMovement> existing, Long supplierId, String note, Map<Long, LineSpec> requested) {
        Map<Long, LineSpec> stored = new HashMap<>();
        for (StockMovement m : existing) {
            if (!Objects.equals(m.getSupplierId(), supplierId) || !Objects.equals(cleanOptional(m.getReason()), note)) {
                throw new AppException(InventoryErrorCode.BATCH_CODE_CONFLICT);
            }
            stored.put(m.getVariantId(), new LineSpec(m.getDelta(), m.getUnitCost()));
        }
        if (!stored.equals(requested)) {
            throw new AppException(InventoryErrorCode.BATCH_CODE_CONFLICT);
        }
    }

    private TreeMap<Long, Integer> validatePositiveQtyMap(Map<Long, Integer> input, InventoryErrorCode errorCode) {
        if (input == null || input.isEmpty()) {
            throw new AppException(errorCode);
        }
        TreeMap<Long, Integer> sorted = new TreeMap<>();
        for (Map.Entry<Long, Integer> entry : input.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) {
                throw new AppException(errorCode);
            }
            sorted.put(entry.getKey(), entry.getValue());
        }
        return sorted;
    }

    private SupplierResponse toSupplierDto(Supplier s) {
        return new SupplierResponse(s.getId(), s.getCode(), s.getName(), s.getPhone(), s.getEmail(), s.getAddress(), s.isActive());
    }

    private String normalizeCode(String raw) {
        return raw.trim().toUpperCase(Locale.ROOT);
    }

    private String cleanOptional(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
