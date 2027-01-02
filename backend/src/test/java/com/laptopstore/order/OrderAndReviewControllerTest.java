package com.laptopstore.order;

import com.laptopstore.auth.api.SessionValidationApi;
import com.laptopstore.common.exception.AppException;
import com.laptopstore.common.exception.GlobalExceptionHandler;
import com.laptopstore.config.SecurityConfig;
import com.laptopstore.inventory.exception.InventoryErrorCode;
import com.laptopstore.order.controller.AdminOrderController;
import com.laptopstore.order.controller.CustomerOrderController;
import com.laptopstore.order.dto.OrderItemResponse;
import com.laptopstore.order.dto.OrderMoneySummary;
import com.laptopstore.order.dto.OrderResponse;
import com.laptopstore.order.dto.OrderStatusHistoryResponse;
import com.laptopstore.order.dto.WarrantyItemResponse;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.entity.PaymentMethod;
import com.laptopstore.order.entity.PaymentStatus;
import com.laptopstore.order.exception.OrderErrorCode;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderActorResolver;
import com.laptopstore.order.service.OrderService;
import com.laptopstore.order.service.OrderWarrantyService;
import com.laptopstore.review.controller.AdminReviewController;
import com.laptopstore.review.controller.ReviewController;
import com.laptopstore.review.dto.ProductReviewSummaryResponse;
import com.laptopstore.review.dto.PublicReviewResponse;
import com.laptopstore.review.dto.ReviewResponse;
import com.laptopstore.review.exception.ReviewErrorCode;
import com.laptopstore.review.service.ReviewService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
    CustomerOrderController.class,
    AdminOrderController.class,
    ReviewController.class,
    AdminReviewController.class
})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class OrderAndReviewControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-26T04:00:00Z");
    private static final OrderActor CUSTOMER = new OrderActor(10L, "buyer@laptopstore.vn", "Khách A", "CUSTOMER");
    private static final OrderActor ADMIN = new OrderActor(99L, "admin@laptopstore.vn", "Admin", "ADMIN");

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private SessionValidationApi sessionValidationApi;

    @MockitoBean
    private OrderService orderService;

    @MockitoBean
    private OrderWarrantyService warrantyService;

    @MockitoBean
    private ReviewService reviewService;

    @MockitoBean
    private OrderActorResolver actorResolver;

    @Test
    void anonymousRequestsReturnUnauthorizedForPrivateRoutes() throws Exception {
        mvc.perform(get("/api/v1/orders")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/warranties")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/orders/1/reviews")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post("/api/v1/orders/1/reviews")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":100,\"rating\":5,\"body\":\"Tốt\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/admin/orders")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/admin/reviews")).andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(orderService, warrantyService, reviewService, actorResolver);
    }

    @Test
    void anonymousVisitorCanReadPublicProductReviewsAndSummaryWithoutInternalIds() throws Exception {
        PublicReviewResponse review = new PublicReviewResponse(
            50L, "Khách A", "A32", "i5 / 32 / 512", 5, "Rất tốt", NOW
        );
        when(reviewService.listProductReviews(10L)).thenReturn(List.of(review));
        when(reviewService.getProductReviewSummary(10L)).thenReturn(
            new ProductReviewSummaryResponse(10L, 1L, 5.0, Map.of(5, 1L, 4, 0L, 3, 0L, 2, 0L, 1, 0L))
        );

        mvc.perform(get("/api/v1/products/10/reviews"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(50))
            .andExpect(jsonPath("$[0].userName").value("Khách A"))
            .andExpect(jsonPath("$[0].sku").value("A32"))
            .andExpect(jsonPath("$[0].configuration").value("i5 / 32 / 512"))
            .andExpect(jsonPath("$[0].rating").value(5))
            .andExpect(jsonPath("$[0].body").value("Rất tốt"))
            .andExpect(jsonPath("$[0].createdAt").isString())
            .andExpect(jsonPath("$[0].userId").doesNotHaveJsonPath())
            .andExpect(jsonPath("$[0].orderId").doesNotHaveJsonPath())
            .andExpect(jsonPath("$[0].orderItemId").doesNotHaveJsonPath())
            .andExpect(jsonPath("$[0].productId").doesNotHaveJsonPath())
            .andExpect(jsonPath("$[0].visible").doesNotHaveJsonPath());

        mvc.perform(get("/api/v1/products/10/reviews/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.reviewCount").value(1))
            .andExpect(jsonPath("$.averageRating").value(5.0));

        verifyNoInteractions(actorResolver);
    }

    @Test
    void customerIsForbiddenFromAdminEndpointsAndWriteRequiresCsrf() throws Exception {
        mvc.perform(get("/api/v1/admin/orders").with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/v1/admin/orders/1/confirm").with(csrf()).with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/v1/admin/orders/1/cancel").with(csrf()).with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get("/api/v1/admin/warranties").with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(patch("/api/v1/admin/reviews/1/visibility")
                .with(csrf())
                .with(user("buyer@laptopstore.vn").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visible\":false}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/v1/orders/1/reviews")
                .with(user("buyer@laptopstore.vn").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":100,\"rating\":5,\"body\":\"Thiếu CSRF\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(post("/api/v1/orders/1/reviews")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":100,\"rating\":5,\"body\":\"Admin không được viết review\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/v1/admin/orders/1/cancel")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Thiếu CSRF\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(patch("/api/v1/admin/reviews/1/visibility")
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visible\":false}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        verifyNoInteractions(orderService, warrantyService, reviewService);
    }

    @Test
    void customerCanListViewCancelOrdersAndReadWarranties() throws Exception {
        when(actorResolver.resolve()).thenReturn(CUSTOMER);
        OrderResponse sample = sampleOrder(1L, OrderStatus.PENDING);
        when(orderService.listMyOrders(CUSTOMER, null)).thenReturn(List.of(sample));
        when(orderService.getOrderDetail(1L, CUSTOMER)).thenReturn(sample);
        when(orderService.cancelOrder(1L, CUSTOMER, "Đổi ý")).thenReturn(sampleOrder(1L, OrderStatus.CANCELLED));
        when(warrantyService.listMyWarranties(CUSTOMER)).thenReturn(List.of(
            new WarrantyItemResponse(
                100L, 1L, "DH1", 10L, "A32", "Mẫu A15", "i5 / 32 / 512", 1, 12,
                LocalDate.of(2026, 3, 15), LocalDate.of(2027, 3, 15), true
            )
        ));

        mvc.perform(get("/api/v1/orders").with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].orderCode").value("DH1"))
            .andExpect(jsonPath("$[0].totalDue").value(17600000));

        mvc.perform(get("/api/v1/orders/1").with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.items[0].sku").value("A32"));

        mvc.perform(post("/api/v1/orders/1/cancel")
                .with(csrf())
                .with(user("buyer@laptopstore.vn").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Đổi ý\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        mvc.perform(get("/api/v1/warranties").with(user("buyer@laptopstore.vn").roles("CUSTOMER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].sku").value("A32"))
            .andExpect(jsonPath("$[0].active").value(true));
    }

    @Test
    void customerReviewWriteEnforcesValidationAndOwnership() throws Exception {
        when(actorResolver.resolve()).thenReturn(CUSTOMER);
        ReviewResponse review = new ReviewResponse(
            50L, 100L, 1L, 10L, 10L, "Khách A", "A32", "i5 / 32 / 512", 5, "Rất tốt", true, NOW
        );
        when(reviewService.createReview(eq(1L), eq(CUSTOMER), any())).thenReturn(review);
        when(reviewService.createReview(eq(2L), eq(CUSTOMER), any()))
            .thenThrow(new AppException(ReviewErrorCode.REVIEW_ACCESS_DENIED));

        mvc.perform(post("/api/v1/orders/1/reviews")
                .with(csrf())
                .with(user("buyer@laptopstore.vn").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":100,\"rating\":5,\"body\":\"Rất tốt\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(50))
            .andExpect(jsonPath("$.rating").value(5));

        mvc.perform(post("/api/v1/orders/2/reviews")
                .with(csrf())
                .with(user("buyer@laptopstore.vn").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":100,\"rating\":5,\"body\":\"Đánh giá đơn người khác\"}"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("REVIEW_ACCESS_DENIED"));

        // Validation error khi rating vượt 5 hoặc body trống
        mvc.perform(post("/api/v1/orders/1/reviews")
                .with(csrf())
                .with(user("buyer@laptopstore.vn").roles("CUSTOMER"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"orderItemId\":100,\"rating\":6,\"body\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
            .andExpect(jsonPath("$.fieldErrors.rating").exists())
            .andExpect(jsonPath("$.fieldErrors.body").exists());
    }

    @Test
    void adminExecutesLifecycleTransitionsAndCancelWithCsrf() throws Exception {
        when(actorResolver.requireAdmin()).thenReturn(ADMIN);
        when(orderService.confirmCodOrder(1L, ADMIN)).thenReturn(sampleOrder(1L, OrderStatus.CONFIRMED));
        when(orderService.cancelOrder(1L, ADMIN, "Hết hàng")).thenReturn(sampleOrder(1L, OrderStatus.CANCELLED));
        when(orderService.shipOrder(1L, ADMIN, "VN-100")).thenReturn(sampleOrder(1L, OrderStatus.SHIPPING));
        when(orderService.deliverOrder(1L, ADMIN)).thenReturn(sampleOrder(1L, OrderStatus.DELIVERED));
        when(orderService.markOrderReturning(1L, ADMIN, "Khách từ chối nhận")).thenReturn(sampleOrder(1L, OrderStatus.RETURNING));
        when(orderService.completeOrderReturn(eq(1L), eq(ADMIN), any())).thenReturn(sampleOrder(1L, OrderStatus.RETURNED));
        when(reviewService.updateReviewVisibility(50L, false)).thenReturn(
            new ReviewResponse(50L, 100L, 1L, 10L, 10L, "Khách A", "A32", "i5 / 32 / 512", 5, "Rất tốt", false, NOW)
        );

        mvc.perform(post("/api/v1/admin/orders/1/confirm")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CONFIRMED"));

        mvc.perform(post("/api/v1/admin/orders/1/cancel")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Hết hàng\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("CANCELLED"));

        mvc.perform(post("/api/v1/admin/orders/1/ship")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"trackingCode\":\"VN-100\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("SHIPPING"));

        mvc.perform(post("/api/v1/admin/orders/1/deliver")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("DELIVERED"));

        mvc.perform(post("/api/v1/admin/orders/1/returning")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Khách từ chối nhận\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RETURNING"));

        // Kiểm tra cả field "reason" alias lẫn "note"
        mvc.perform(post("/api/v1/admin/orders/1/returned")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lines\":[{\"variantId\":10,\"goodQty\":0,\"damagedQty\":1,\"reason\":\"Móp vỏ\"}]}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RETURNED"));

        mvc.perform(patch("/api/v1/admin/reviews/50/visibility")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"visible\":false}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.visible").value(false));

        verify(orderService).completeOrderReturn(eq(1L), eq(ADMIN), any());
    }

    @Test
    void mapsAppExceptionToStandardApiErrorJson() throws Exception {
        when(actorResolver.requireAdmin()).thenReturn(ADMIN);
        when(orderService.confirmCodOrder(2L, ADMIN))
            .thenThrow(InventoryErrorCode.STOCK_UNAVAILABLE.forField("A32", "Cần 1, còn bán 0."));

        mvc.perform(post("/api/v1/admin/orders/2/confirm")
                .with(csrf())
                .with(user("admin@laptopstore.vn").roles("ADMIN")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.status").value(409))
            .andExpect(jsonPath("$.code").value("STOCK_UNAVAILABLE"))
            .andExpect(jsonPath("$.message").value(InventoryErrorCode.STOCK_UNAVAILABLE.message()))
            .andExpect(jsonPath("$.fieldErrors.A32").value("Cần 1, còn bán 0."));
    }

    private static OrderResponse sampleOrder(Long id, OrderStatus status) {
        return new OrderResponse(
            id,
            "DH" + id,
            CUSTOMER.id(),
            UUID.randomUUID(),
            "Khách A",
            "0901234567",
            "123 Lê Lợi, Q.1",
            PaymentMethod.COD,
            status,
            status == OrderStatus.DELIVERED ? PaymentStatus.PAID : PaymentStatus.UNPAID,
            1L,
            "LAP300",
            17_900_000L,
            300_000L,
            0L,
            17_600_000L,
            null,
            null,
            null,
            null,
            status == OrderStatus.DELIVERED ? NOW : null,
            status == OrderStatus.SHIPPING ? "VN-100" : null,
            status == OrderStatus.CANCELLED ? "Đổi ý" : null,
            status == OrderStatus.RETURNING ? "Khách từ chối nhận" : null,
            status == OrderStatus.DELIVERED ? NOW : null,
            NOW,
            status == OrderStatus.PENDING,
            new OrderMoneySummary(17_600_000L, 0L, 0L, 0L, 17_600_000L),
            List.of(new OrderItemResponse(
                100L, id, 10L, 1L, "A32", "Mẫu A15", "i5 / 32 / 512", 17_900_000L, 1, 17_900_000L, 12,
                null, null, null, false
            )),
            List.of(new OrderStatusHistoryResponse(
                1L, id, null, status, CUSTOMER.id(), "Khách A", "Init", NOW
            )),
            null
        );
    }
}
