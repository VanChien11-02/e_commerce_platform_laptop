package com.laptopstore.order.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Cổng giao tiếp TV3 (order) -> TV5 (inventory) chạy trong cùng giao dịch @Transactional.
 */
public interface OrderInventoryPort {

    void lockVariantsAscending(Collection<Long> variantIds);

    void requireStock(Map<Long, Integer> variantQuantities);

    void exportForOrder(Long orderId, Map<Long, Integer> variantQuantities, Long actorId, String reason);

    void returnForOrder(Long orderId, List<ReturnStockLineCommand> lines, Long actorId);
}
