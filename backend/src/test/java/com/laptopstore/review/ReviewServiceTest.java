package com.laptopstore.review;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.review.dto.CreateReviewRequest;
import com.laptopstore.review.dto.ProductReviewSummaryResponse;
import com.laptopstore.review.dto.PublicReviewResponse;
import com.laptopstore.review.dto.ReviewResponse;
import com.laptopstore.review.entity.Review;
import com.laptopstore.review.exception.ReviewErrorCode;
import com.laptopstore.review.repository.ReviewReadRepository;
import com.laptopstore.review.repository.ReviewRepository;
import com.laptopstore.review.service.ReviewService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-26T05:00:00Z");
    private static final OrderActor OWNER = new OrderActor(10L, "owner@test.vn", "Nguyễn Văn A", "CUSTOMER");
    private static final OrderActor OTHER = new OrderActor(11L, "other@test.vn", "Trần Thị B", "CUSTOMER");
    private static final OrderActor ADMIN = new OrderActor(99L, "admin@test.vn", "Admin", "ADMIN");

    @Mock
    private ReviewRepository reviewRepository;

    @Mock
    private ReviewReadRepository reviewReadRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private OrderClock orderClock;

    private ReviewService reviewService;

    @BeforeEach
    void setUp() {
        reviewService = new ReviewService(
            reviewRepository,
            reviewReadRepository,
            orderRepository,
            orderItemRepository,
            orderClock
        );
        lenient().when(orderClock.now()).thenReturn(NOW);
    }

    @Test
    void createReviewSucceedsForOwnerOfDeliveredOrder() {
        Order order = order(1L, OWNER.id(), OrderStatus.DELIVERED);
        OrderItem item = item(101L, 1L, "A32");
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(order));
        when(orderItemRepository.findByIdAndOrderId(101L, 1L)).thenReturn(Optional.of(item));
        when(reviewRepository.existsByOrderItemId(101L)).thenReturn(false);
        when(reviewRepository.saveAndFlush(any(Review.class))).thenAnswer(inv -> {
            Review r = inv.getArgument(0);
            r.setId(500L);
            return r;
        });
        when(reviewReadRepository.findByIdDetailed(500L)).thenReturn(Optional.of(
            new ReviewReadRepository.ReviewDetailRow(
                500L, 101L, 1L, 10L, OWNER.id(), OWNER.fullName(), "A32", "i5 / 32 / 512", 5, "Máy chạy mát, đúng cấu hình", true, NOW
            )
        ));

        ReviewResponse res = reviewService.createReview(1L, OWNER, new CreateReviewRequest(101L, 5, "  Máy chạy mát, đúng cấu hình  "));

        assertThat(res.id()).isEqualTo(500L);
        assertThat(res.rating()).isEqualTo(5);
        assertThat(res.sku()).isEqualTo("A32");
        assertThat(res.visible()).isTrue();
    }

    @Test
    void createReviewRejectsNonOwnerIncludingAdmin() {
        Order order = order(1L, OWNER.id(), OrderStatus.DELIVERED);
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> reviewService.createReview(1L, OTHER, new CreateReviewRequest(101L, 5, "Đánh giá hộ")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(app.errorCode()).isEqualTo(ReviewErrorCode.REVIEW_ACCESS_DENIED);
            });

        assertThatThrownBy(() -> reviewService.createReview(1L, ADMIN, new CreateReviewRequest(101L, 5, "Admin đánh giá hộ")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.FORBIDDEN);
                assertThat(app.errorCode()).isEqualTo(ReviewErrorCode.REVIEW_ACCESS_DENIED);
            });

        verify(reviewRepository, never()).saveAndFlush(any());
    }

    @Test
    void createReviewRejectsNonDeliveredOrderAndDuplicateItemReview() {
        Order shipping = order(2L, OWNER.id(), OrderStatus.SHIPPING);
        when(orderRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(shipping));

        assertThatThrownBy(() -> reviewService.createReview(2L, OWNER, new CreateReviewRequest(101L, 4, "Chưa giao")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> assertThat(((AppException) ex).errorCode()).isEqualTo(ReviewErrorCode.ORDER_NOT_DELIVERED));

        Order delivered = order(3L, OWNER.id(), OrderStatus.DELIVERED);
        OrderItem item = item(102L, 3L, "A32");
        when(orderRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(delivered));
        when(orderItemRepository.findByIdAndOrderId(102L, 3L)).thenReturn(Optional.of(item));
        when(reviewRepository.existsByOrderItemId(102L)).thenReturn(true);

        assertThatThrownBy(() -> reviewService.createReview(3L, OWNER, new CreateReviewRequest(102L, 5, "Đánh giá lần 2")))
            .isInstanceOf(AppException.class)
            .satisfies(ex -> {
                AppException app = (AppException) ex;
                assertThat(app.errorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(app.errorCode()).isEqualTo(ReviewErrorCode.ALREADY_REVIEWED);
            });
    }

    @Test
    void productReviewSummaryComputesRoundedAverageAndStarCounts() {
        when(reviewReadRepository.findVisibleByProductId(10L)).thenReturn(List.of(
            new ReviewReadRepository.ReviewDetailRow(1L, 101L, 1L, 10L, 10L, "A", "A32", "i5", 5, "Tốt", true, NOW),
            new ReviewReadRepository.ReviewDetailRow(2L, 102L, 2L, 10L, 11L, "B", "A16", "i5", 4, "Ổn", true, NOW),
            new ReviewReadRepository.ReviewDetailRow(3L, 103L, 3L, 10L, 12L, "C", "A32", "i5", 5, "Đẹp", true, NOW)
        ));

        ProductReviewSummaryResponse summary = reviewService.getProductReviewSummary(10L);

        assertThat(summary.reviewCount()).isEqualTo(3L);
        assertThat(summary.averageRating()).isEqualTo(4.7);
        assertThat(summary.ratingCounts().get(5)).isEqualTo(2L);
        assertThat(summary.ratingCounts().get(4)).isEqualTo(1L);
        assertThat(summary.ratingCounts().get(1)).isEqualTo(0L);

        List<PublicReviewResponse> publicReviews = reviewService.listProductReviews(10L);
        assertThat(publicReviews).hasSize(3);
        assertThat(publicReviews.getFirst()).isEqualTo(
            new PublicReviewResponse(1L, "A", "A32", "i5", 5, "Tốt", NOW)
        );
    }

    @Test
    void adminCanToggleReviewVisibility() {
        Review entity = new Review(101L, (short) 5, "Tốt", true, NOW);
        entity.setId(77L);
        when(reviewRepository.findById(77L)).thenReturn(Optional.of(entity));
        when(reviewRepository.saveAndFlush(entity)).thenReturn(entity);
        when(reviewReadRepository.findByIdDetailed(77L)).thenReturn(Optional.of(
            new ReviewReadRepository.ReviewDetailRow(77L, 101L, 1L, 10L, 10L, "A", "A32", "i5", 5, "Tốt", false, NOW)
        ));

        ReviewResponse updated = reviewService.updateReviewVisibility(77L, false);
        assertThat(entity.isVisible()).isFalse();
        assertThat(updated.visible()).isFalse();
    }

    private static Order order(Long id, Long userId, OrderStatus status) {
        Order o = new Order();
        o.setId(id);
        o.setUserId(userId);
        o.setStatus(status);
        return o;
    }

    private static OrderItem item(Long id, Long orderId, String sku) {
        OrderItem i = new OrderItem();
        i.setId(id);
        i.setOrderId(orderId);
        i.setSku(sku);
        i.setConfiguration("i5 / 32 / 512");
        return i;
    }
}
