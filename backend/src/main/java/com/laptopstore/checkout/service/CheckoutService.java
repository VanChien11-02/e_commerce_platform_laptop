package com.laptopstore.checkout.service;

import com.laptopstore.cart.exception.CartErrorCode;
import com.laptopstore.cart.repository.CartRepository;
import com.laptopstore.catalog.service.CatalogService;
import com.laptopstore.checkout.dto.*;
import com.laptopstore.checkout.exception.CheckoutErrorCode;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.service.OrderCreationService;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.entity.UserRole;
import com.laptopstore.voucher.service.VoucherPricingService;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class CheckoutService {
    private final CartRepository carts;
    private final UserAccountApi users;
    private final CatalogService catalog;
    private final InventoryService inventory;
    private final VoucherPricingService vouchers;
    private final OrderCreationService orders;
    private final OrderClock clock;
    public CheckoutService(CartRepository carts, UserAccountApi users, CatalogService catalog,
        InventoryService inventory, VoucherPricingService vouchers, OrderCreationService orders, OrderClock clock) {
        this.carts = carts; this.users = users; this.catalog = catalog; this.inventory = inventory;
        this.vouchers = vouchers; this.orders = orders; this.clock = clock;
    }
    public CheckoutQuote preview(Long userId, CheckoutPreviewRequest request) {
        lockBuyer(userId); validateSelection(request.cartItemIds());
        return quote(userId, request.cartItemIds(), request.voucherCode()).value();
    }
    public OrderResponse findAttempt(Long userId, UUID requestKey) {
        // Khóa buyer để đợi transaction đặt hàng đang chạy, sau đó mới kết luận chưa có đơn.
        lockBuyer(userId);
        return orders.lockBuyerAndFindExistingOrder(userId, requestKey)
            .orElseThrow(() -> new AppException(CheckoutErrorCode.CHECKOUT_ATTEMPT_NOT_FOUND));
    }
    public OrderResponse place(Long userId, CheckoutOrderRequest request) {
        validateSelection(request.cartItemIds()); validateExpectedSelection(request);
        lockBuyer(userId);
        var old = orders.lockBuyerAndFindExistingOrder(userId, request.requestKey());
        if (old.isPresent()) {
            if (!matchesExisting(old.get(), request)) throw new AppException(CheckoutErrorCode.CHECKOUT_REQUEST_KEY_REUSED);
            return old.get();
        }
        if (request.paymentMethod() != PaymentMethod.COD) throw new AppException(CheckoutErrorCode.CHECKOUT_PAYMENT_UNAVAILABLE);
        var calculated = quote(userId, request.cartItemIds(), request.voucherCode());
        if (!matchesQuote(calculated.value(), request.expectedQuote())) throw new AppException(CheckoutErrorCode.CHECKOUT_QUOTE_CHANGED);
        var q = calculated.value();
        var snapshots = q.items().stream().map(item -> new CreateOrderCommand.ItemSnapshot(item.variantId(),
            item.productName(), item.sku(), item.configuration(), item.warrantyMonths(), item.unitPrice(), item.quantity())).toList();
        var order = orders.createOrder(new CreateOrderCommand(userId, request.requestKey(), null, request.recipientName(),
            request.recipientPhone(), request.shippingAddress(), PaymentMethod.COD, calculated.voucherId(), request.voucherCode(),
            q.discountAmount(), 0, null, null, null, null, snapshots));
        carts.deleteSelected(userId, request.cartItemIds());
        return order;
    }
    private record Calculated(CheckoutQuote value, Long voucherId) {}
    private Calculated quote(Long userId, List<Long> ids, String voucherCode) {
        var lines = carts.selected(userId, ids);
        if (lines.size() != ids.size()) throw new AppException(CartErrorCode.CART_ITEM_NOT_FOUND);
        Long voucherId = vouchers.lock(voucherCode);
        var quantities = new TreeMap<Long, Integer>();
        for (var line : lines) quantities.put(line.variantId(), line.quantity());
        inventory.requireStock(quantities); // Khóa SKU theo ID; COD chỉ kiểm tra, chưa giữ máy.
        long subtotal = 0;
        var items = new ArrayList<CheckoutQuote.Item>();
        for (var line : lines) {
            var sku = catalog.getVariantForOrder(line.variantId());
            long price = sku.effectivePrice();
            if (price <= 0 || price > CartRepository.MAX_SAFE_MONEY / line.quantity()) throw new AppException(CartErrorCode.CART_TOTAL_TOO_LARGE);
            long total = price * line.quantity();
            if (total > CartRepository.MAX_SAFE_MONEY - subtotal) throw new AppException(CartErrorCode.CART_TOTAL_TOO_LARGE);
            subtotal += total;
            items.add(new CheckoutQuote.Item(line.id(), line.variantId(), sku.sku(), sku.productName(), sku.configuration(),
                sku.warrantyMonths(), line.quantity(), price, total));
        }
        long discount = vouchers.discount(voucherId, userId, subtotal);
        return new Calculated(new CheckoutQuote(List.copyOf(items), subtotal, discount, 0, subtotal - discount,
            voucherCode, clock.now(), List.of(PaymentMethod.COD)), voucherId);
    }
    private void lockBuyer(Long userId) {
        users.lockForSession(userId).filter(user -> user.role() == UserRole.CUSTOMER)
            .orElseThrow(() -> new AppException(CartErrorCode.CART_ACCOUNT_UNAVAILABLE));
    }
    private void validateSelection(List<Long> ids) {
        if (new HashSet<>(ids).size() != ids.size()) throw new AppException(CheckoutErrorCode.CHECKOUT_INVALID_SELECTION);
    }
    private void validateExpectedSelection(CheckoutOrderRequest request) {
        var expected = request.expectedQuote().items();
        var ids = expected.stream().map(CheckoutOrderRequest.ExpectedItem::cartItemId).toList();
        var variants = expected.stream().map(CheckoutOrderRequest.ExpectedItem::variantId).toList();
        if (new HashSet<>(ids).size() != ids.size() || new HashSet<>(variants).size() != variants.size()
            || !new HashSet<>(ids).equals(new HashSet<>(request.cartItemIds())))
            throw new AppException(CheckoutErrorCode.CHECKOUT_INVALID_SELECTION);
    }
    private boolean matchesQuote(CheckoutQuote quote, CheckoutOrderRequest.ExpectedQuote expected) {
        if (quote.discountAmount() != expected.discountAmount() || quote.totalDue() != expected.totalDue() || quote.items().size() != expected.items().size()) return false;
        return quote.items().stream().allMatch(item -> expected.items().stream().anyMatch(e ->
            item.cartItemId().equals(e.cartItemId()) && item.variantId().equals(e.variantId()) && item.quantity() == e.quantity() && item.unitPrice() == e.unitPrice()));
    }
    private boolean matchesExisting(OrderResponse order, CheckoutOrderRequest request) {
        if (!Objects.equals(order.recipientName(), request.recipientName()) || !Objects.equals(order.recipientPhone(), request.recipientPhone())
            || !Objects.equals(order.shippingAddress(), request.shippingAddress()) || order.paymentMethod() != request.paymentMethod()
            || !Objects.equals(order.voucherCode(), request.voucherCode()) || order.discountAmount() != request.expectedQuote().discountAmount()
            || order.totalDue() != request.expectedQuote().totalDue() || order.items().size() != request.expectedQuote().items().size()) return false;
        return order.items().stream().allMatch(item -> request.expectedQuote().items().stream().anyMatch(e ->
            item.variantId().equals(e.variantId()) && item.quantity() == e.quantity() && item.unitPrice() == e.unitPrice()));
    }
}
