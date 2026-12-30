package com.laptopstore.inventory;

import com.laptopstore.catalog.dto.SkuInventoryRow;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.dto.*;
import com.laptopstore.inventory.entity.StockMovement;
import com.laptopstore.inventory.entity.StockMovementKind;
import com.laptopstore.inventory.entity.Supplier;
import com.laptopstore.inventory.repository.InventoryReadRepository;
import com.laptopstore.inventory.repository.StockMovementRepository;
import com.laptopstore.inventory.repository.SupplierRepository;
import com.laptopstore.inventory.service.InventoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.InvalidDataAccessResourceUsageException;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock SupplierRepository supplierRepo;
    @Mock StockMovementRepository movementRepo;
    @Mock InventoryReadRepository readRepo;
    @Mock CatalogReadRepository catalogReadRepo;

    @InjectMocks InventoryService service;

    @Test
    void importRejectsSameSkuWithDifferentUnitCost() {
        var req = new ImportStockBatchRequest(
            1L, "LO-DIFF",
            List.of(
                new ImportBatchLineRequest(10L, 1, 15_000_000L),
                new ImportBatchLineRequest(10L, 2, 16_000_000L)
            ),
            null
        );

        assertThatThrownBy(() -> service.importStockBatch(1L, req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> assertThat(((AppException) e).errorCode().code()).isEqualTo("INVALID_IMPORT_LINE"));
    }

    @Test
    void importRejectsIntegerOverflowWhenMergingDuplicateSku() {
        var req = new ImportStockBatchRequest(
            1L, "LO-OVF",
            List.of(
                new ImportBatchLineRequest(10L, Integer.MAX_VALUE, 15_000_000L),
                new ImportBatchLineRequest(10L, 1, 15_000_000L)
            ),
            null
        );

        assertThatThrownBy(() -> service.importStockBatch(1L, req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> assertThat(((AppException) e).errorCode().code()).isEqualTo("INVALID_IMPORT_LINE"));
    }

    @Test
    void importMergesDuplicateSkuWithSameUnitCost() {
        Supplier supplier = new Supplier("NCC-1", "NCC", null, null, null, true);
        ReflectionTestUtils.setField(supplier, "id", 1L);

        when(movementRepo.findByKindAndReferenceCodeOrderByVariantIdAsc(StockMovementKind.IMPORT, "LO-MERGE"))
            .thenReturn(List.of());
        when(supplierRepo.findById(1L)).thenReturn(Optional.of(supplier));
        when(readRepo.lockVariantsForUpdateAscending(any())).thenReturn(List.of(10L));
        when(movementRepo.saveAll(anyList())).thenAnswer(inv -> {
            List<StockMovement> list = inv.getArgument(0);
            ReflectionTestUtils.setField(list.get(0), "id", 99L);
            return list;
        });
        when(readRepo.findMovementResponsesByIds(List.of(99L))).thenReturn(List.of(
            new StockMovementResponse(99L, 10L, "A15-32", StockMovementKind.IMPORT, 5, 0,
                1L, "NCC-1", "LO-MERGE", 15_000_000L, null, "ghi chú", 1L, "Admin", Instant.now())
        ));

        var req = new ImportStockBatchRequest(
            1L, " lo-merge ",
            List.of(
                new ImportBatchLineRequest(10L, 2, 15_000_000L),
                new ImportBatchLineRequest(10L, 3, 15_000_000L)
            ),
            " ghi chú "
        );

        ImportStockBatchResponse res = service.importStockBatch(1L, req);
        assertThat(res.replayed()).isFalse();
        assertThat(res.referenceCode()).isEqualTo("LO-MERGE");
        assertThat(res.movements()).hasSize(1);
        assertThat(res.movements().get(0).delta()).isEqualTo(5);
    }

    @Test
    void createSupplierMapsUniqueCodeRaceTo409() {
        when(supplierRepo.existsByCode("NCC-RACE")).thenReturn(false);
        var cve = new ConstraintViolationException("dup", new SQLException("dup", "23505"), "suppliers_code_key");
        when(supplierRepo.saveAndFlush(any(Supplier.class)))
            .thenThrow(new DataIntegrityViolationException("dup", cve));

        var req = new SaveSupplierRequest("ncc-race", "NCC Race", null, null, null, true);

        assertThatThrownBy(() -> service.createSupplier(req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("SUPPLIER_CODE_EXISTS");
            });
    }

    @Test
    void createSupplierRethrowsUnknownDataIntegrityViolation() {
        when(supplierRepo.existsByCode("NCC-ERR")).thenReturn(false);
        var cve = new ConstraintViolationException("other", new SQLException("other", "23503"), "other_constraint");
        var original = new DataIntegrityViolationException("other", cve);
        when(supplierRepo.saveAndFlush(any(Supplier.class))).thenThrow(original);

        var req = new SaveSupplierRequest("ncc-err", "NCC Err", null, null, null, true);

        assertThatThrownBy(() -> service.createSupplier(req)).isSameAs(original);
    }

    @Test
    void importReplayRejectsDifferentNote() {
        StockMovement oldRow = StockMovement.importMovement(10L, 2, 1L, "LO-NOTE", 15_000_000L, "Ghi chú cũ", 1L);
        when(movementRepo.findByKindAndReferenceCodeOrderByVariantIdAsc(StockMovementKind.IMPORT, "LO-NOTE"))
            .thenReturn(List.of(oldRow));

        var req = new ImportStockBatchRequest(
            1L, "LO-NOTE",
            List.of(new ImportBatchLineRequest(10L, 2, 15_000_000L)),
            "Ghi chú mới"
        );

        assertThatThrownBy(() -> service.importStockBatch(1L, req))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("BATCH_CODE_CONFLICT");
            });
    }

    @Test
    void requireStockMapsPostgresExceptions() {
        when(readRepo.lockVariantStatesAscending(any()))
            .thenReturn(Map.of(10L, new InventoryReadRepository.VariantLockState(10L, "A15-32", true, true)));
        when(catalogReadRepo.getInventoryByVariantIds(any()))
            .thenReturn(Map.of(10L, new SkuInventoryRow(10L, "A15-32", 5, 0, 0, 5)));

        doThrow(new InvalidDataAccessResourceUsageException("ERROR: STOCK_UNAVAILABLE"))
            .when(readRepo).callRequireStock(any(), any());

        assertThatThrownBy(() -> service.requireStock(Map.of(10L, 1)))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("STOCK_UNAVAILABLE");
            });

        doThrow(new InvalidDataAccessResourceUsageException("ERROR: INVALID_STOCK_REQUEST"))
            .when(readRepo).callRequireStock(any(), any());

        assertThatThrownBy(() -> service.requireStock(Map.of(10L, 1)))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.BAD_REQUEST);
                assertThat(ex.errorCode().code()).isEqualTo("INVALID_STOCK_REQUEST");
            });
    }

    @Test
    void requireStockReportsLackingSkuDetailsBeforeCallingSqlFunction() {
        when(readRepo.lockVariantStatesAscending(any())).thenReturn(Map.of(
            10L, new InventoryReadRepository.VariantLockState(10L, "A15-16", true, true),
            11L, new InventoryReadRepository.VariantLockState(11L, "A15-32", true, true)
        ));
        when(catalogReadRepo.getInventoryByVariantIds(any())).thenReturn(Map.of(
            10L, new SkuInventoryRow(10L, "A15-16", 2, 0, 0, 2),
            11L, new SkuInventoryRow(11L, "A15-32", 1, 0, 1, 0)
        ));

        assertThatThrownBy(() -> service.requireStock(Map.of(10L, 1, 11L, 1)))
            .isInstanceOf(AppException.class)
            .satisfies(e -> {
                AppException ex = (AppException) e;
                assertThat(ex.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(ex.errorCode().code()).isEqualTo("STOCK_UNAVAILABLE");
                assertThat(ex.fieldErrors()).containsKey("A15-32").doesNotContainKey("A15-16");
            });

        verify(readRepo, never()).callRequireStock(any(), any());
    }

    @Test
    void exportStockChecksOrderItemsMatchAndOnHand() {
        when(readRepo.lockVariantsForUpdateAscending(any())).thenReturn(List.of(10L));
        when(readRepo.lockOrderAndGetStatus(50L)).thenReturn(Optional.of("CONFIRMED"));
        when(movementRepo.existsByOrderIdAndVariantIdAndKind(50L, 10L, StockMovementKind.EXPORT)).thenReturn(false);
        when(readRepo.getOrderItemsByOrderId(50L)).thenReturn(Map.of(10L, 2));

        assertThatThrownBy(() -> service.exportStock(50L, Map.of(10L, 1), 1L))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("EXPORT_ORDER_ITEMS_MISMATCH");

        when(catalogReadRepo.getInventoryByVariantIds(any()))
            .thenReturn(Map.of(10L, new SkuInventoryRow(10L, "SKU", 1, 0, 2, -1)));

        assertThatThrownBy(() -> service.exportStock(50L, Map.of(10L, 2), 1L))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("INSUFFICIENT_ON_HAND");
    }

    @Test
    void returnStockRejectsDuplicateExceedingAndMissingReason() {
        assertThatThrownBy(() -> service.returnStock(50L, List.of(new ReturnStockLine(10L, 0, 1, "  ")), 1L))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("REASON_REQUIRED");

        when(readRepo.lockOrderAndGetStatus(50L)).thenReturn(Optional.of("RETURNING"));
        when(readRepo.lockVariantsForUpdateAscending(any())).thenReturn(List.of(10L));
        when(movementRepo.existsByOrderIdAndVariantIdAndKind(50L, 10L, StockMovementKind.RETURN)).thenReturn(true);

        assertThatThrownBy(() -> service.returnStock(50L, List.of(new ReturnStockLine(10L, 1, 0, null)), 1L))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("RETURN_ALREADY_RECORDED");

        when(movementRepo.existsByOrderIdAndVariantIdAndKind(50L, 10L, StockMovementKind.RETURN)).thenReturn(false);
        when(readRepo.lockOrderAndGetStatus(50L)).thenReturn(Optional.of("SHIPPING"));
        assertThatThrownBy(() -> service.returnStock(50L, List.of(new ReturnStockLine(10L, 1, 0, null)), 1L))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("ORDER_NOT_RETURNING");

        when(readRepo.lockOrderAndGetStatus(50L)).thenReturn(Optional.of("RETURNING"));
        StockMovement exported = StockMovement.exportMovement(10L, 1, 50L, "export", 1L);
        when(movementRepo.findByOrderIdAndKindOrderByVariantIdAsc(50L, StockMovementKind.EXPORT))
            .thenReturn(List.of(exported));

        assertThatThrownBy(() -> service.returnStock(50L, List.of(new ReturnStockLine(10L, 1, 1, "Móp góc")), 1L))
            .isInstanceOf(AppException.class)
            .extracting(e -> ((AppException) e).errorCode().code())
            .isEqualTo("RETURN_QUANTITY_MISMATCH");
    }
}
