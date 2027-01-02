package com.laptopstore.cart.controller;

import com.laptopstore.cart.dto.AddCartItemRequest;
import com.laptopstore.cart.dto.UpdateCartItemRequest;
import com.laptopstore.cart.dto.CartLineResponse;
import com.laptopstore.cart.service.CartService;
import com.laptopstore.common.identity.CurrentUserProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cart")
@SecurityRequirement(name = "bearerAuth")
public class CartController {
    private final CartService carts;
    private final CurrentUserProvider current;
    public CartController(CartService carts, CurrentUserProvider current) { this.carts = carts; this.current = current; }
    @GetMapping
    @Operation(summary = "CUSTOMER · Giỏ của tôi, giá và tồn hiện tại; chưa giữ hàng")
    public List<CartLineResponse> list() { return carts.list(current.require().userId()); }

    @PostMapping("/items")
    @Operation(summary = "CUSTOMER · Thêm số lượng vào SKU; 201 dòng mới, 200 cộng dòng cũ")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public ResponseEntity<CartLineResponse> add(@Valid @RequestBody AddCartItemRequest value) {
        var result = carts.add(current.require().userId(), value.variantId(), value.quantity());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.line());
    }
    @PatchMapping("/items/{id}")
    @Operation(summary = "CUSTOMER · Đặt số lượng mới của dòng giỏ mình sở hữu")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public CartLineResponse update(@PathVariable @Positive Long id, @Valid @RequestBody UpdateCartItemRequest value) {
        return carts.update(current.require().userId(), id, value.quantity());
    }
    @DeleteMapping("/items/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "CUSTOMER · Xóa dòng của mình, gửi lặp vẫn 204")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public void delete(@PathVariable @Positive Long id) { carts.delete(current.require().userId(), id); }
}
