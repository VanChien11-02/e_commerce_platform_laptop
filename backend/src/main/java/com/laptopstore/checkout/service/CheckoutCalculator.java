package com.laptopstore.checkout.service;
import com.laptopstore.cart.exception.CartErrorCode;
import com.laptopstore.cart.repository.CartRepository;
import com.laptopstore.catalog.service.CatalogService;
import com.laptopstore.checkout.dto.CheckoutQuote;
import com.laptopstore.checkout.exception.CheckoutErrorCode;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.inventory.service.InventoryService;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.port.DeliverySnapshot;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.payment.port.QrPaymentPolicy;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.voucher.service.VoucherPricingService;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation=Propagation.MANDATORY)
public class CheckoutCalculator {
    public record Calculated(CheckoutQuote value,Long voucherId){}
    private final CartRepository carts;private final CatalogService catalog;private final InventoryService inventory;
    private final VoucherPricingService vouchers;private final OrderClock clock;
    private final QrPaymentPolicy qrPolicy;
    public CheckoutCalculator(CartRepository carts,CatalogService catalog,InventoryService inventory,VoucherPricingService vouchers,OrderClock clock,QrPaymentPolicy qrPolicy){this.carts=carts;this.catalog=catalog;this.inventory=inventory;this.vouchers=vouchers;this.clock=clock;this.qrPolicy=qrPolicy;}
    public static void validateSelection(List<Long> ids){
        if(ids==null||ids.isEmpty()||ids.size()>100||ids.stream().anyMatch(id->id==null||id<=0)||new HashSet<>(ids).size()!=ids.size())throw new AppException(CheckoutErrorCode.CHECKOUT_INVALID_SELECTION);
    }
    public Calculated calculate(Long userId,List<Long> ids,String voucherCode,DeliverySnapshot delivery,Instant expiresAt){
        validateSelection(ids);var lines=carts.selected(userId,ids);
        if(lines.size()!=ids.size())throw new AppException(CartErrorCode.CART_ITEM_NOT_FOUND);
        Long voucherId=vouchers.lock(voucherCode);var quantities=new TreeMap<Long,Integer>();
        for(var line:lines)quantities.put(line.variantId(),line.quantity());inventory.requireStock(quantities);
        long subtotal=0;var items=new ArrayList<CheckoutQuote.Item>();
        for(var line:lines){var sku=catalog.getVariantForOrder(line.variantId());long price=sku.effectivePrice();
            if(price<=0||price>CartRepository.MAX_SAFE_MONEY/line.quantity())throw new AppException(CartErrorCode.CART_TOTAL_TOO_LARGE);
            long total=price*line.quantity();if(total>CartRepository.MAX_SAFE_MONEY-subtotal)throw new AppException(CartErrorCode.CART_TOTAL_TOO_LARGE);subtotal+=total;
            items.add(new CheckoutQuote.Item(line.id(),line.variantId(),sku.sku(),sku.productName(),sku.configuration(),sku.warrantyMonths(),line.quantity(),price,total));
        }
        long discount=vouchers.discount(voucherId,userId,subtotal),net=subtotal-discount;
        if(delivery.fee()<0||delivery.fee()>CartRepository.MAX_SAFE_MONEY-net)throw new AppException(CartErrorCode.CART_TOTAL_TOO_LARGE);
        var serverNow=clock.now();var methods=new ArrayList<>(List.of(PaymentMethod.COD));
        try{qrPolicy.assertWithinQrHours(serverNow);methods.add(PaymentMethod.QR);}catch(AppException failure){if(failure.errorCode()!=PaymentErrorCode.QR_OUTSIDE_HOURS)throw failure;}
        return new Calculated(new CheckoutQuote(List.copyOf(items),subtotal,discount,delivery.fee(),net+delivery.fee(),voucherCode,serverNow,List.copyOf(methods),delivery.quoteId(),expiresAt,delivery),voucherId);
    }
}
