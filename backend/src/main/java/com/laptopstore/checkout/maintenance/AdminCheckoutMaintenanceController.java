package com.laptopstore.checkout.maintenance;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/checkout")
@SecurityRequirement(name="bearerAuth")
public class AdminCheckoutMaintenanceController {
    public record CleanupRequest(@NotNull @JsonDeserialize(using=StrictBoolean.class) Boolean dryRun) {}
    public static class StrictBoolean extends JsonDeserializer<Boolean> {
        @Override public Boolean deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            if (parser.currentToken()!=JsonToken.VALUE_TRUE && parser.currentToken()!=JsonToken.VALUE_FALSE)
                return (Boolean)context.handleUnexpectedToken(Boolean.class,parser);
            return parser.getBooleanValue();
        }
    }
    private final QuoteMaintenanceService service;
    public AdminCheckoutMaintenanceController(QuoteMaintenanceService service) { this.service=service; }
    @GetMapping("/maintenance")
    @Operation(summary="ADMIN · Thống kê quote hết hạn và bảng phí giao hàng đang dùng")
    public QuoteMaintenanceService.Status status() { return service.status(); }
    @PostMapping("/quotes/cleanup")
    @Operation(summary="ADMIN · Chạy thử hoặc dọn một batch quote chưa tạo đơn đã quá hạn lưu giữ")
    @Parameter(name="X-XSRF-TOKEN",in=ParameterIn.HEADER,required=true)
    public QuoteMaintenanceService.Run cleanup(@Valid @RequestBody CleanupRequest input) { return service.run(input.dryRun()); }
}
