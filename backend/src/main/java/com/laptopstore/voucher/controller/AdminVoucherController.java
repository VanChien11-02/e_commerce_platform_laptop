package com.laptopstore.voucher.controller;

import com.laptopstore.voucher.dto.SaveVoucherRequest;
import com.laptopstore.voucher.dto.SetVoucherActiveRequest;
import com.laptopstore.voucher.dto.VoucherResponse;
import com.laptopstore.voucher.service.AdminVoucherService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/vouchers")
@SecurityRequirement(name = "bearerAuth")
public class AdminVoucherController {
    private final AdminVoucherService service;
    public AdminVoucherController(AdminVoucherService service) { this.service = service; }

    @GetMapping
    @Operation(summary = "ADMIN · Danh sách voucher và lượt dùng hiện tại")
    public List<VoucherResponse> list() { return service.list(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "ADMIN · Tạo voucher")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public VoucherResponse create(@Valid @RequestBody SaveVoucherRequest value) { return service.create(value); }

    @PutMapping("/{id}")
    @Operation(summary = "ADMIN · Thay cấu hình voucher, giữ nguyên snapshot đơn cũ")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public VoucherResponse update(@PathVariable @Positive Long id, @Valid @RequestBody SaveVoucherRequest value) {
        return service.update(id, value);
    }

    @PatchMapping("/{id}/active")
    @Operation(summary = "ADMIN · Đặt trạng thái active, an toàn khi gửi lặp")
    @Parameter(name = "X-XSRF-TOKEN", in = ParameterIn.HEADER, required = true)
    public VoucherResponse active(@PathVariable @Positive Long id, @Valid @RequestBody SetVoucherActiveRequest value) {
        return service.setActive(id, value.active());
    }
}
