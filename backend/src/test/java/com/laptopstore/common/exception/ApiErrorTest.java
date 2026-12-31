package com.laptopstore.common.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.laptopstore.auth.exception.AuthErrorCode;
import com.laptopstore.catalog.exception.CatalogErrorCode;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.payment.exception.PaymentErrorCode;
import com.laptopstore.review.exception.ReviewErrorCode;
import com.laptopstore.security.exception.SecurityErrorCode;
import com.laptopstore.user.exception.UserErrorCode;
import com.laptopstore.voucher.exception.VoucherErrorCode;
import com.laptopstore.cart.exception.CartErrorCode;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static com.laptopstore.common.exception.CommonErrorCode.VALIDATION_ERROR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiErrorTest {
    @Test
    void modulesUseDistinctStableCodes() {
        var codes = Stream.of(CommonErrorCode.values(), UserErrorCode.values(),
                        AuthErrorCode.values(), SecurityErrorCode.values(),
                        PaymentErrorCode.values(), CatalogErrorCode.values(),
                        InventoryErrorCode.values(), OrderErrorCode.values(), ReviewErrorCode.values(), VoucherErrorCode.values(), CartErrorCode.values())
                .flatMap(java.util.Arrays::stream).map(ErrorCode::code).toList();
        assertThat(codes).doesNotHaveDuplicates().allMatch(code -> code.matches("[A-Z][A-Z0-9_]+"));
    }

    @Test
    void capturesPublicFieldsWithoutExposingCause() throws Exception {
        var fields = new HashMap<>(Map.of("name", "Bắt buộc."));
        var invalid = new ValidationException(fields);
        fields.clear();
        var response = ApiError.from(invalid);
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.message()).isEqualTo("Dữ liệu không hợp lệ.");
        assertThat(response.fieldErrors()).containsOnlyKeys("name");
        assertThatThrownBy(response.fieldErrors()::clear).isInstanceOf(UnsupportedOperationException.class);
        var cause = new IllegalStateException("secret");
        var failure = new AppException(VALIDATION_ERROR, cause);
        assertThat(failure.getCause()).isSameAs(cause);
        var json = new ObjectMapper().valueToTree(ApiError.from(failure));
        assertThat(json.size()).isEqualTo(4);
        assertThat(json.path("fieldErrors").isObject()).isTrue();
        assertThat(json.toString()).doesNotContain("secret", "cause", "stackTrace");
    }
}
