package com.laptopstore.checkout.service;
import com.laptopstore.cart.exception.CartErrorCode;
import com.laptopstore.checkout.delivery.DeliveryPolicy;
import com.laptopstore.checkout.dto.CheckoutPreviewRequest;
import com.laptopstore.checkout.dto.CheckoutQuote;
import com.laptopstore.checkout.repository.CheckoutQuoteRepository;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.port.DeliverySnapshot;
import com.laptopstore.user.api.UserAccountApi;
import com.laptopstore.user.entity.UserRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CheckoutQuoteService {
    private final UserAccountApi users;private final CheckoutCalculator calculator;private final CheckoutQuoteRepository quotes;private final DeliveryPolicy policy;
    public CheckoutQuoteService(UserAccountApi users,CheckoutCalculator calculator,CheckoutQuoteRepository quotes,DeliveryPolicy policy){this.users=users;this.calculator=calculator;this.quotes=quotes;this.policy=policy;}
    @Transactional
    public CheckoutQuote issue(Long userId,CheckoutPreviewRequest request,DeliverySnapshot delivery){
        users.lockForSession(userId).filter(user->user.role()==UserRole.CUSTOMER).orElseThrow(()->new AppException(CartErrorCode.CART_ACCOUNT_UNAVAILABLE));
        var provisional=calculator.calculate(userId,request.cartItemIds(),request.voucherCode(),delivery,null).value();
        var quote=new CheckoutQuote(provisional.items(),provisional.subtotal(),provisional.discountAmount(),provisional.shippingFee(),provisional.totalDue(),provisional.voucherCode(),provisional.serverNow(),provisional.availablePaymentMethods(),delivery.quoteId(),provisional.serverNow().plusSeconds(policy.ttlSeconds()),delivery);
        quotes.save(userId,quote);return quote;
    }
}
