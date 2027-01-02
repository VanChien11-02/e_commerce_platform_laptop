package com.laptopstore.checkout.service;

import com.laptopstore.cart.exception.CartErrorCode;
import com.laptopstore.cart.repository.CartRepository;
import com.laptopstore.checkout.delivery.DeliveryPolicy;
import com.laptopstore.checkout.dto.*;
import com.laptopstore.checkout.exception.CheckoutErrorCode;
import com.laptopstore.checkout.repository.CheckoutQuoteRepository;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.port.CreateOrderCommand;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.service.OrderCreationService;
import com.laptopstore.payment.port.QrPaymentPolicy;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.entity.UserRole;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CheckoutService {
    private final CartRepository carts;
    private final UserAccountApi users;
    private final OrderCreationService orders;
    private final OrderClock clock;
    private final DeliveryPolicy deliveryPolicy;
    private final CheckoutQuoteService issuer;
    private final CheckoutQuoteRepository quotes;
    private final CheckoutCalculator calculator;
    private final QrPaymentPolicy qrPolicy;
    public CheckoutService(CartRepository carts,UserAccountApi users,OrderCreationService orders,OrderClock clock,
        DeliveryPolicy deliveryPolicy,CheckoutQuoteService issuer,CheckoutQuoteRepository quotes,CheckoutCalculator calculator,QrPaymentPolicy qrPolicy){
        this.carts=carts;this.users=users;this.orders=orders;this.clock=clock;this.deliveryPolicy=deliveryPolicy;this.issuer=issuer;this.quotes=quotes;this.calculator=calculator;
        this.qrPolicy=qrPolicy;
    }
    // No transaction here: provider resolution must finish before buyer/voucher/SKU locks.
    public CheckoutQuote preview(Long userId,CheckoutPreviewRequest request){
        CheckoutCalculator.validateSelection(request.cartItemIds());
        var delivery=deliveryPolicy.resolve(request.deliveryMethod(),request.shippingAddress(),UUID.randomUUID());
        return issuer.issue(userId,request,delivery);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public OrderResponse findAttempt(Long userId,UUID requestKey){
        lockBuyer(userId);
        return orders.lockBuyerAndFindExistingOrder(userId,requestKey).orElseThrow(()->new AppException(CheckoutErrorCode.CHECKOUT_ATTEMPT_NOT_FOUND));
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public OrderResponse place(Long userId,CheckoutOrderRequest request){
        CheckoutCalculator.validateSelection(request.cartItemIds());validateExpectedSelection(request);lockBuyer(userId);
        var existing=orders.lockBuyerAndFindExistingOrder(userId,request.requestKey());
        var stored=quotes.lock(userId,request.quoteId());
        if(existing.isPresent()){
            if(stored.isEmpty()||!matchesContext(stored.get().quote(),request)||!matchesExisting(existing.get(),request))throw new AppException(CheckoutErrorCode.CHECKOUT_REQUEST_KEY_REUSED);
            return existing.get(); // Replay is valid even after quote TTL or voucher exhaustion.
        }
        var issued=stored.orElseThrow(()->new AppException(CheckoutErrorCode.CHECKOUT_QUOTE_NOT_FOUND));
        if(issued.orderId()!=null)throw new AppException(CheckoutErrorCode.CHECKOUT_QUOTE_USED);
        requireCurrent(issued);
        if(!matchesContext(issued.quote(),request))throw new AppException(CheckoutErrorCode.CHECKOUT_QUOTE_CHANGED);
        // TV4's independent cleanup must finish before this transaction holds voucher/SKU locks.
        if(request.paymentMethod()==PaymentMethod.QR)qrPolicy.prepareBeforeStockLock(userId);
        var fresh=calculator.calculate(userId,request.cartItemIds(),request.voucherCode(),issued.quote().delivery(),issued.expiresAt());
        if(!samePricesAndItems(fresh.value(),issued.quote()))throw new AppException(CheckoutErrorCode.CHECKOUT_QUOTE_CHANGED);
        requireCurrent(issued); // Includes time spent waiting on SKU/voucher locks.
        String orderCode=request.paymentMethod()==PaymentMethod.QR?"DH"+UUID.randomUUID().toString().replace("-","").substring(0,10).toUpperCase(Locale.ROOT):null;
        var terms=request.paymentMethod()==PaymentMethod.QR?qrPolicy.issueTermsAfterStockLock(orderCode):null;
        requireCurrent(issued);
        var q=fresh.value();var snapshots=q.items().stream().map(i->new CreateOrderCommand.ItemSnapshot(i.variantId(),i.productName(),i.sku(),i.configuration(),i.warrantyMonths(),i.unitPrice(),i.quantity())).toList();
        var order=orders.createOrder(new CreateOrderCommand(userId,request.requestKey(),orderCode,request.recipientName(),request.recipientPhone(),q.delivery().destinationAddress(),request.paymentMethod(),
            fresh.voucherId(),q.voucherCode(),q.discountAmount(),q.shippingFee(),terms==null?null:terms.transferCode(),terms==null?null:terms.createdAt(),terms==null?null:terms.payBy(),terms==null?null:terms.holdUntil(),snapshots,q.delivery()));
        quotes.consume(q.quoteId(),order.id());carts.deleteSelected(userId,request.cartItemIds());return order;
    }
    private void requireCurrent(CheckoutQuoteRepository.Stored stored){
        if(!clock.now().isBefore(stored.expiresAt()))throw new AppException(CheckoutErrorCode.CHECKOUT_QUOTE_EXPIRED);
        if(!deliveryPolicy.isCurrent(stored.quote().delivery()))throw new AppException(CheckoutErrorCode.DELIVERY_POLICY_CHANGED);
    }
    private void lockBuyer(Long userId){users.lockForSession(userId).filter(user->user.role()==UserRole.CUSTOMER).orElseThrow(()->new AppException(CartErrorCode.CART_ACCOUNT_UNAVAILABLE));}
    private void validateExpectedSelection(CheckoutOrderRequest request){
        var ids=request.expectedQuote().items().stream().map(CheckoutOrderRequest.ExpectedItem::cartItemId).toList();
        var variants=request.expectedQuote().items().stream().map(CheckoutOrderRequest.ExpectedItem::variantId).toList();
        if(new HashSet<>(ids).size()!=ids.size()||new HashSet<>(variants).size()!=variants.size()||!new HashSet<>(ids).equals(new HashSet<>(request.cartItemIds())))throw new AppException(CheckoutErrorCode.CHECKOUT_INVALID_SELECTION);
    }
    private boolean matchesContext(CheckoutQuote q,CheckoutOrderRequest request){
        if(!q.quoteId().equals(request.quoteId())||q.delivery().method()!=request.deliveryMethod()||!q.delivery().destinationAddress().equals(DeliveryPolicy.normalize(request.shippingAddress()))
            ||!Objects.equals(q.voucherCode(),request.voucherCode())||q.discountAmount()!=request.expectedQuote().discountAmount()||q.shippingFee()!=request.expectedQuote().shippingFee()||q.totalDue()!=request.expectedQuote().totalDue()
            ||q.items().size()!=request.expectedQuote().items().size())return false;
        return q.items().stream().allMatch(i->request.expectedQuote().items().stream().anyMatch(e->i.cartItemId().equals(e.cartItemId())&&i.variantId().equals(e.variantId())&&i.quantity()==e.quantity()&&i.unitPrice()==e.unitPrice()));
    }
    private boolean samePricesAndItems(CheckoutQuote a,CheckoutQuote b){return a.items().equals(b.items())&&a.subtotal()==b.subtotal()&&a.discountAmount()==b.discountAmount()&&a.shippingFee()==b.shippingFee()&&a.totalDue()==b.totalDue()&&Objects.equals(a.voucherCode(),b.voucherCode());}
    private boolean matchesExisting(OrderResponse order,CheckoutOrderRequest request){
        return Objects.equals(order.recipientName(),request.recipientName())&&Objects.equals(order.recipientPhone(),request.recipientPhone())&&Objects.equals(order.shippingAddress(),DeliveryPolicy.normalize(request.shippingAddress()))
            &&order.paymentMethod()==request.paymentMethod()&&order.delivery()!=null&&order.delivery().quoteId().equals(request.quoteId())&&order.delivery().method()==request.deliveryMethod();
    }
}
