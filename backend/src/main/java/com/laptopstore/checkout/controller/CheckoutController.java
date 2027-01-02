package com.laptopstore.checkout.controller;

import com.laptopstore.checkout.dto.*;
import com.laptopstore.checkout.service.CheckoutService;
import com.laptopstore.common.identity.CurrentUserProvider;
import com.laptopstore.order.dto.OrderResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;
import com.laptopstore.checkout.delivery.DeliveryPolicy;
import com.laptopstore.checkout.delivery.DeliveryDtos;

@RestController
@RequestMapping("/api/v1/checkout")
@SecurityRequirement(name = "bearerAuth")
public class CheckoutController {
    private final CheckoutService checkout;
    private final CurrentUserProvider current;
    private final DeliveryPolicy delivery;
    public CheckoutController(CheckoutService checkout,CurrentUserProvider current,DeliveryPolicy delivery){this.checkout=checkout;this.current=current;this.delivery=delivery;}
    @GetMapping("/delivery-settings")
    @Operation(summary="CUSTOMER · Điểm nhận tại cửa hàng và nguồn dữ liệu tuyến đường")
    public DeliveryDtos.Settings settings(){return delivery.settings();}
    @PostMapping("/delivery-options")
    @Operation(summary="CUSTOMER · Lựa chọn giao hàng, phí máy chủ; chưa tạo quote đặt hàng")
    @Parameter(name="X-XSRF-TOKEN",in=ParameterIn.HEADER,required=true)
    public DeliveryDtos.Options options(@Valid @RequestBody DeliveryDtos.OptionsRequest request){return delivery.options(request.shippingAddress());}
    @PostMapping("/preview")
    @Operation(summary = "CUSTOMER · Báo giá các dòng đã chọn, không giữ kho hoặc tiêu lượt voucher")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public CheckoutQuote preview(@Valid @RequestBody CheckoutPreviewRequest request) { return checkout.preview(current.require().userId(), request); }
    @PostMapping("/orders")
    @Operation(summary = "CUSTOMER · Tạo đơn COD hoặc QR nguyên tử; cùng requestKey/nội dung trả đơn cũ")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public OrderResponse place(@Valid @RequestBody CheckoutOrderRequest request) { return checkout.place(current.require().userId(), request); }
    @GetMapping("/orders/by-request-key/{requestKey}")
    @Operation(summary = "CUSTOMER · Khôi phục kết quả đặt hàng sau mất phản hồi, chỉ đơn của mình")
    public OrderResponse find(@PathVariable UUID requestKey) { return checkout.findAttempt(current.require().userId(), requestKey); }
}
