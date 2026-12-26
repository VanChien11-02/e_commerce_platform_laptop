package com.laptopstore.inventory.controller;

import com.laptopstore.catalog.dto.UpdateActiveRequest;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.inventory.dto.AdjustStockRequest;
import com.laptopstore.inventory.dto.ImportStockBatchRequest;
import com.laptopstore.inventory.dto.ImportStockBatchResponse;
import com.laptopstore.inventory.dto.InventorySkuResponse;
import com.laptopstore.inventory.dto.SaveSupplierRequest;
import com.laptopstore.inventory.dto.StockMovementResponse;
import com.laptopstore.inventory.dto.SupplierResponse;
import com.laptopstore.inventory.entity.StockMovementKind;
import com.laptopstore.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminInventoryController {
    private final InventoryService inventoryService;
    private final CurrentUserProvider currentUserProvider;

    public AdminInventoryController(InventoryService inventoryService, CurrentUserProvider currentUserProvider) {
        this.inventoryService = inventoryService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/inventory")
    public List<InventorySkuResponse> getInventory() {
        return inventoryService.listInventory();
    }

    @GetMapping("/inventory/movements")
    public List<StockMovementResponse> getMovements(
        @RequestParam(required = false) Long variantId,
        @RequestParam(required = false) StockMovementKind kind,
        @RequestParam(required = false) String referenceCode
    ) {
        return inventoryService.listMovements(variantId, kind, referenceCode);
    }

    @PostMapping("/inventory/imports")
    public ResponseEntity<ImportStockBatchResponse> importBatch(
        @Valid @RequestBody ImportStockBatchRequest payload
    ) {
        Long actorId = currentUserProvider.require().userId();
        ImportStockBatchResponse response = inventoryService.importStockBatch(actorId, payload);
        HttpStatus status = response.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(response);
    }

    @PostMapping("/inventory/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse adjust(
        @Valid @RequestBody AdjustStockRequest payload
    ) {
        Long actorId = currentUserProvider.require().userId();
        return inventoryService.adjustStock(actorId, payload);
    }

    @GetMapping("/suppliers")
    public List<SupplierResponse> getSuppliers() {
        return inventoryService.listSuppliers();
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierResponse createSupplier(@Valid @RequestBody SaveSupplierRequest payload) {
        return inventoryService.createSupplier(payload);
    }

    @PutMapping("/suppliers/{id}")
    public SupplierResponse updateSupplier(@PathVariable Long id, @Valid @RequestBody SaveSupplierRequest payload) {
        return inventoryService.updateSupplier(id, payload);
    }

    @PatchMapping("/suppliers/{id}/active")
    public SupplierResponse patchSupplierActive(
        @PathVariable Long id,
        @Valid @RequestBody UpdateActiveRequest payload
    ) {
        return inventoryService.setSupplierActive(id, payload.active());
    }
}
