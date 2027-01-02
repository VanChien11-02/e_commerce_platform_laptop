package com.laptopstore.cart.service;

import com.laptopstore.cart.dto.CartLineResponse;
import com.laptopstore.cart.exception.CartErrorCode;
import com.laptopstore.cart.repository.CartRepository;
import com.laptopstore.catalog.repository.CatalogReadRepository;
import com.laptopstore.catalog.service.CatalogService;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.ValidationException;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.entity.UserRole;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {
    public record AddResult(CartLineResponse line, boolean created) {}
    private final CartRepository carts;
    private final UserAccountApi users;
    private final CatalogService catalog;
    private final InventoryService inventory;
    private final CatalogReadRepository catalogRead;
    public CartService(CartRepository carts, UserAccountApi users, CatalogService catalog,
                       InventoryService inventory, CatalogReadRepository catalogRead) {
        this.carts = carts; this.users = users; this.catalog = catalog; this.inventory = inventory; this.catalogRead = catalogRead;
    }

    @Transactional(readOnly = true)
    public List<CartLineResponse> list(Long userId) {
        return carts.list(userId);
    }

    @Transactional
    public AddResult add(Long userId, Long variantId, int quantity) {
        lockBuyer(userId);
        inventory.lockVariants(List.of(variantId));
        var old = carts.byVariant(userId, variantId);
        long next = (long) old.map(CartRepository.StoredLine::quantity).orElse(0) + quantity;
        if (next > Integer.MAX_VALUE) throw new ValidationException(Map.of("quantity", "Số lượng vượt giới hạn."));
        validateVariant(variantId, (int) next);
        Long id;
        if (old.isPresent()) { id = old.get().id(); carts.update(userId, id, (int) next); }
        else id = carts.insert(userId, variantId, (int) next);
        return new AddResult(requireLine(userId, id, true), old.isEmpty());
    }

    @Transactional
    public CartLineResponse update(Long userId, Long id, int quantity) {
        lockBuyer(userId);
        var item = carts.owned(userId, id).orElseThrow(() -> new AppException(CartErrorCode.CART_ITEM_NOT_FOUND));
        inventory.lockVariants(List.of(item.variantId()));
        validateVariant(item.variantId(), quantity);
        carts.update(userId, id, quantity);
        return requireLine(userId, id, quantity >= item.quantity());
    }

    @Transactional
    public void delete(Long userId, Long id) { lockBuyer(userId); carts.delete(userId, id); }

    private void lockBuyer(Long userId) {
        users.lockForSession(userId).filter(user -> user.role() == UserRole.CUSTOMER)
            .orElseThrow(() -> new AppException(CartErrorCode.CART_ACCOUNT_UNAVAILABLE));
    }
    private void validateVariant(Long id, int quantity) {
        var variant = catalog.getVariantForOrder(id);
        if (!variant.productActive() || !variant.variantActive()) throw new AppException(CartErrorCode.CART_VARIANT_UNAVAILABLE);
        var stock = catalogRead.getInventoryByVariantIds(List.of(id)).get(id);
        long available = stock == null ? 0 : stock.availableQty();
        if (quantity > available) throw new AppException(CartErrorCode.CART_STOCK_UNAVAILABLE,
            Map.of("quantity", "Hiện chỉ còn " + Math.max(0, available) + " máy có thể bán."));
    }
    private CartLineResponse requireLine(Long userId, Long id, boolean enforceSafeTotal) {
        var lines = list(userId);
        // Không tạo/tăng giỏ vượt miền tiền an toàn. Luôn cho giảm hoặc xóa giỏ đã bị đổi giá.
        if (enforceSafeTotal) {
            long subtotal = 0;
            for (var line : lines) {
                if (line.lineTotal() == null || line.lineTotal() > CartRepository.MAX_SAFE_MONEY - subtotal)
                    throw new AppException(CartErrorCode.CART_TOTAL_TOO_LARGE);
                subtotal += line.lineTotal();
            }
        }
        return lines.stream().filter(line -> line.id().equals(id)).findFirst()
            .orElseThrow(() -> new AppException(CartErrorCode.CART_ITEM_NOT_FOUND));
    }
}
