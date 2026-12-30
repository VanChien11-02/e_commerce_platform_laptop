package com.laptopstore.config;

import com.laptopstore.inventory.dto.ReturnStockLine;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.order.port.OrderInventoryPort;
import com.laptopstore.order.port.ReturnStockLineCommand;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Adapter tích hợp chiều TV3 ({@code order}) → TV5 ({@code inventory}).
 * Ưu tiên thay thế {@code JdbcOrderInventoryAdapter} ({@code @Fallback}) để mọi thao tác
 * khóa SKU, kiểm tra tồn khả dụng, xuất kho và nhận hoàn đều đi qua {@link InventoryService}
 * trong cùng giao dịch của bên gọi.
 */
@Component
public class OrderInventoryAdapter implements OrderInventoryPort {

    private final InventoryService inventoryService;

    public OrderInventoryAdapter(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @Override
    public void lockVariantsAscending(Collection<Long> variantIds) {
        inventoryService.lockVariants(variantIds);
    }

    @Override
    public void requireStock(Map<Long, Integer> variantQuantities) {
        inventoryService.requireStock(variantQuantities);
    }

    @Override
    public void exportForOrder(Long orderId, Map<Long, Integer> variantQuantities, Long actorId, String reason) {
        inventoryService.exportStock(orderId, variantQuantities, actorId);
    }

    @Override
    public void returnForOrder(Long orderId, List<ReturnStockLineCommand> lines, Long actorId) {
        List<ReturnStockLine> mappedLines = lines == null
            ? null
            : lines.stream()
                .map(line -> line == null ? null : new ReturnStockLine(
                    line.variantId(),
                    line.goodQty(),
                    line.damagedQty(),
                    line.reason()
                ))
                .toList();
        inventoryService.returnStock(orderId, mappedLines, actorId);
    }
}
