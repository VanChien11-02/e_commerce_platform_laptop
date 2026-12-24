package com.laptopstore.inventory.service;

import com.laptopstore.catalog.dto.SkuInventoryRow;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.common.AppException;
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
import com.laptopstore.inventory.repository.InventoryReadRepository;
import com.laptopstore.inventory.repository.StockMovementRepository;
import com.laptopstore.inventory.repository.SupplierRepository;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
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
    public Long resolveActorId(String principalName) {
        if (principalName == null || principalName.isBlank()) {
            throw new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Thiếu thông tin người dùng.");
        }
        return readRepo.findActiveUserIdByEmail(principalName)
            .orElseThrow(() -> new AppException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Không tìm thấy tài khoản quản trị hợp lệ."));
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
            throw new AppException(HttpStatus.CONFLICT, "SUPPLIER_CODE_EXISTS", "Mã nhà cung cấp đã tồn tại.");
        }
        Supplier saved = supplierRepo.save(new Supplier(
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
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SUPPLIER_NOT_FOUND", "Không tìm thấy nhà cung cấp."));
        String code = normalizeCode(req.code());
        if (supplierRepo.existsByCodeAndIdNot(code, id)) {
            throw new AppException(HttpStatus.CONFLICT, "SUPPLIER_CODE_EXISTS", "Mã nhà cung cấp đã tồn tại.");
        }
        existing.setCode(code);
        existing.setName(req.name().trim());
        existing.setPhone(cleanOptional(req.phone()));
        existing.setEmail(cleanOptional(req.email()));
        existing.setAddress(cleanOptional(req.address()));
        existing.setActive(req.active());
        return toSupplierDto(existing);
    }

    @Transactional
    public SupplierResponse setSupplierActive(Long id, boolean active) {
        Supplier existing = supplierRepo.findById(id)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "SUPPLIER_NOT_FOUND", "Không tìm thấy nhà cung cấp."));
        existing.setActive(active);
        return toSupplierDto(existing);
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
            .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "INVALID_SUPPLIER", "Nhà cung cấp không hợp lệ hoặc đã tạm ngưng."));

        List<Long> lockedIds = readRepo.lockVariantsForUpdateAscending(merged.keySet());
        if (lockedIds.size() != merged.size()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VARIANT", "Một hoặc nhiều SKU không tồn tại.");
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
            throw new AppException(HttpStatus.BAD_REQUEST, "ZERO_DELTA", "Số lượng chênh lệch phải khác 0.");
        }
        String reason = req.reason().trim();
        if (reason.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Điều chỉnh kiểm kê bắt buộc có lý do.");
        }
        if (!catalogReadRepo.lockVariantForUpdate(req.variantId())) {
            throw new AppException(HttpStatus.NOT_FOUND, "CATALOG_NOT_FOUND", "Không tìm thấy phiên bản SKU.");
        }
        SkuInventoryRow inv = catalogReadRepo.getInventoryByVariantIds(List.of(req.variantId())).get(req.variantId());
        long onHand = inv == null ? 0L : inv.onHand();
        long totalHeld = inv == null ? 0L : (inv.temporaryQty() + inv.confirmedQty());
        long nextOnHand = onHand + (long) req.delta();
        if (req.delta() < 0 && nextOnHand < totalHeld) {
            throw new AppException(
                HttpStatus.CONFLICT,
                "BELOW_HELD_STOCK",
                "Không thể điều chỉnh tồn xuống " + nextOnHand + " vì đang giữ " + totalHeld + " máy cho các đơn hàng."
            );
        }
        StockMovement saved = movementRepo.saveAndFlush(
            StockMovement.adjustmentMovement(req.variantId(), req.delta(), reason, actorId)
        );
        return readRepo.findMovementResponsesByIds(List.of(saved.getId())).get(0);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockVariants(Collection<Long> variantIds) {
        if (variantIds == null || variantIds.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_STOCK_REQUEST", "Danh sách SKU không được rỗng.");
        }
        TreeSet<Long> sorted = new TreeSet<>();
        for (Long id : variantIds) {
            if (id == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_STOCK_REQUEST", "variantId không được null.");
            }
            sorted.add(id);
        }
        List<Long> locked = readRepo.lockVariantsForUpdateAscending(sorted);
        if (locked.size() != sorted.size()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_VARIANT", "Một hoặc nhiều SKU không tồn tại.");
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireStock(Map<Long, Integer> variantQuantities) {
        TreeMap<Long, Integer> sorted = validatePositiveQtyMap(variantQuantities, "INVALID_STOCK_REQUEST");
        Long[] ids = sorted.keySet().toArray(Long[]::new);
        Integer[] qtys = sorted.values().toArray(Integer[]::new);
        try {
            readRepo.callRequireStock(ids, qtys);
        } catch (DataAccessException ex) {
            String msg = NestedExceptionUtils.getMostSpecificCause(ex).getMessage();
            if (msg != null && msg.contains("STOCK_UNAVAILABLE")) {
                throw new AppException(HttpStatus.CONFLICT, "STOCK_UNAVAILABLE", "Một hoặc nhiều SKU không đủ tồn khả dụng.");
            }
            if (msg != null && msg.contains("INVALID_STOCK_REQUEST")) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_STOCK_REQUEST", "Yêu cầu kiểm tra tồn kho không hợp lệ.");
            }
            throw ex;
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void exportStock(Long orderId, Map<Long, Integer> variantQuantities, Long actorId) {
        if (orderId == null || actorId == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_EXPORT_REQUEST", "Thiếu thông tin đơn hàng hoặc người thực hiện.");
        }
        TreeMap<Long, Integer> sorted = validatePositiveQtyMap(variantQuantities, "INVALID_EXPORT_REQUEST");

        // 1. Tự khóa variant tăng dần (vô hại nếu caller đã khóa trước)
        lockVariants(sorted.keySet());

        // 2. Khóa đơn hàng
        String status = readRepo.lockOrderAndGetStatus(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));

        // 3. Kiểm tra đã export trước khi kiểm CONFIRMED để retry luôn trả 409 EXPORT_ALREADY_RECORDED
        for (Long variantId : sorted.keySet()) {
            if (movementRepo.existsByOrderIdAndVariantIdAndKind(orderId, variantId, StockMovementKind.EXPORT)) {
                throw new AppException(HttpStatus.CONFLICT, "EXPORT_ALREADY_RECORDED", "Đơn hàng này đã được xuất kho trước đó.");
            }
        }

        // 4. Kiểm trạng thái đơn = CONFIRMED
        if (!"CONFIRMED".equals(status)) {
            throw new AppException(HttpStatus.CONFLICT, "ORDER_NOT_CONFIRMED", "Chỉ được xuất kho khi đơn đang ở trạng thái CONFIRMED.");
        }

        // 5. Đối chiếu chính xác toàn bộ order_items (không giao từng phần)
        Map<Long, Integer> orderItems = readRepo.getOrderItemsByOrderId(orderId);
        if (!orderItems.equals(sorted)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EXPORT_ORDER_ITEMS_MISMATCH", "Danh sách xuất kho phải khớp toàn bộ dòng và số lượng của đơn hàng.");
        }

        // 6. Kiểm tồn vật lý đủ (tránh tồn âm)
        Map<Long, SkuInventoryRow> invMap = catalogReadRepo.getInventoryByVariantIds(sorted.keySet());
        for (Map.Entry<Long, Integer> entry : sorted.entrySet()) {
            SkuInventoryRow inv = invMap.get(entry.getKey());
            long onHand = inv == null ? 0L : inv.onHand();
            if (onHand < entry.getValue()) {
                throw new AppException(HttpStatus.CONFLICT, "INSUFFICIENT_ON_HAND", "Tồn kho vật lý không đủ để xuất SKU #" + entry.getKey() + ".");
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
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "Thiếu thông tin hoàn hàng.");
        }
        Map<Long, ReturnStockLine> byVariant = new TreeMap<>();
        for (ReturnStockLine line : lines) {
            if (line == null || line.variantId() == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "Dòng hoàn hàng không hợp lệ.");
            }
            if (line.goodQty() < 0 || line.damagedQty() < 0 || (long) line.goodQty() + (long) line.damagedQty() <= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "Số lượng hoàn đạt/lỗi không hợp lệ.");
            }
            if (line.damagedQty() > 0 && cleanOptional(line.reason()) == null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Bắt buộc nhập lý do khi có máy hoàn bị lỗi.");
            }
            if (byVariant.put(line.variantId(), line) != null) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RETURN_REQUEST", "SKU bị trùng trong danh sách hoàn hàng.");
            }
        }

        lockVariants(byVariant.keySet());

        List<StockMovement> toSave = new ArrayList<>();
        for (ReturnStockLine line : byVariant.values().stream().sorted(Comparator.comparing(ReturnStockLine::variantId)).toList()) {
            if (movementRepo.existsByOrderIdAndVariantIdAndKind(orderId, line.variantId(), StockMovementKind.RETURN)) {
                throw new AppException(HttpStatus.CONFLICT, "RETURN_ALREADY_RECORDED", "Dòng SKU này đã được ghi nhận hoàn hàng trước đó.");
            }
            StockMovement exported = movementRepo.findByOrderIdAndVariantIdAndKind(orderId, line.variantId(), StockMovementKind.EXPORT)
                .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "ORDER_ITEM_NOT_EXPORTED", "Dòng SKU chưa từng được xuất kho cho đơn hàng này."));
            long exportedQty = -((long) exported.getDelta());
            if ((long) line.goodQty() + (long) line.damagedQty() > exportedQty) {
                throw new AppException(HttpStatus.BAD_REQUEST, "RETURN_EXCEEDS_EXPORTED", "Tổng số máy hoàn vượt quá số lượng đã xuất.");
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

    private Map<Long, LineSpec> mergeImportLines(List<ImportBatchLineRequest> lines) {
        Map<Long, LineSpec> merged = new TreeMap<>();
        for (ImportBatchLineRequest line : lines) {
            if (line == null || line.variantId() == null || line.quantity() == null || line.unitCost() == null
                || line.quantity() <= 0 || line.unitCost() <= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMPORT_LINE", "Dòng nhập kho không hợp lệ.");
            }
            LineSpec prev = merged.get(line.variantId());
            if (prev != null) {
                if (prev.unitCost() != line.unitCost()) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMPORT_LINE", "Cùng một SKU trong lô không được có hai đơn giá vốn khác nhau.");
                }
                try {
                    int totalQty = Math.addExact(prev.quantity(), line.quantity());
                    merged.put(line.variantId(), new LineSpec(totalQty, prev.unitCost()));
                } catch (ArithmeticException ex) {
                    throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_IMPORT_LINE", "Tổng số lượng nhập vượt quá giới hạn cho phép.");
                }
            } else {
                merged.put(line.variantId(), new LineSpec(line.quantity(), line.unitCost()));
            }
        }
        if (merged.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "EMPTY_BATCH", "Cần ít nhất một dòng SKU để nhập kho.");
        }
        return merged;
    }

    private void verifyReplayMatches(List<StockMovement> existing, Long supplierId, String note, Map<Long, LineSpec> requested) {
        Map<Long, LineSpec> stored = new HashMap<>();
        for (StockMovement m : existing) {
            if (!Objects.equals(m.getSupplierId(), supplierId) || !Objects.equals(cleanOptional(m.getReason()), note)) {
                throw new AppException(HttpStatus.CONFLICT, "BATCH_CODE_CONFLICT", "Mã lô đã tồn tại với thông tin khác.");
            }
            stored.put(m.getVariantId(), new LineSpec(m.getDelta(), m.getUnitCost()));
        }
        if (!stored.equals(requested)) {
            throw new AppException(HttpStatus.CONFLICT, "BATCH_CODE_CONFLICT", "Mã lô đã tồn tại với danh sách SKU hoặc số lượng khác.");
        }
    }

    private TreeMap<Long, Integer> validatePositiveQtyMap(Map<Long, Integer> input, String errorCode) {
        if (input == null || input.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, errorCode, "Danh sách SKU không được rỗng.");
        }
        TreeMap<Long, Integer> sorted = new TreeMap<>();
        for (Map.Entry<Long, Integer> entry : input.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue() <= 0) {
                throw new AppException(HttpStatus.BAD_REQUEST, errorCode, "SKU và số lượng phải lớn hơn 0.");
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
