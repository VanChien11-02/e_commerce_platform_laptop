package com.laptopstore.review.service;

import com.laptopstore.common.AppException;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.port.OrderClock;
import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderItemRepository;
import com.laptopstore.order.repository.OrderRepository;
import com.laptopstore.review.dto.CreateReviewRequest;
import com.laptopstore.review.dto.ProductReviewSummaryResponse;
import com.laptopstore.review.dto.ReviewResponse;
import com.laptopstore.review.entity.Review;
import com.laptopstore.review.repository.ReviewReadRepository;
import com.laptopstore.review.repository.ReviewRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final ReviewReadRepository reviewReadRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderClock orderClock;

    public ReviewService(
        ReviewRepository reviewRepository,
        ReviewReadRepository reviewReadRepository,
        OrderRepository orderRepository,
        OrderItemRepository orderItemRepository,
        OrderClock orderClock
    ) {
        this.reviewRepository = reviewRepository;
        this.reviewReadRepository = reviewReadRepository;
        this.orderRepository = orderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderClock = orderClock;
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> listProductReviews(Long productId) {
        return reviewReadRepository.findVisibleByProductId(productId).stream()
            .map(ReviewService::toResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    public ProductReviewSummaryResponse getProductReviewSummary(Long productId) {
        List<ReviewReadRepository.ReviewDetailRow> rows = reviewReadRepository.findVisibleByProductId(productId);
        Map<Integer, Long> counts = new LinkedHashMap<>();
        for (int star = 5; star >= 1; star--) {
            counts.put(star, 0L);
        }
        long sum = 0L;
        for (ReviewReadRepository.ReviewDetailRow row : rows) {
            sum += row.rating();
            counts.computeIfPresent(row.rating(), (k, v) -> v + 1L);
        }
        Double avg = rows.isEmpty()
            ? null
            : BigDecimal.valueOf((double) sum / rows.size()).setScale(1, RoundingMode.HALF_UP).doubleValue();
        return new ProductReviewSummaryResponse(productId, rows.size(), avg, counts);
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> listOrderReviews(Long orderId, OrderActor actor) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if (!actor.isAdmin() && !order.getUserId().equals(actor.id())) {
            throw new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Bạn không có quyền xem đánh giá của đơn hàng này.");
        }
        return reviewReadRepository.findByOrderId(orderId).stream()
            .map(ReviewService::toResponse)
            .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResponse createReview(Long orderId, OrderActor actor, CreateReviewRequest req) {
        if (req == null || req.orderItemId() == null || req.rating() == null) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_REVIEW", "Thiếu thông tin đánh giá.");
        }
        if (req.rating() < 1 || req.rating() > 5) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_RATING", "Điểm đánh giá từ 1 đến 5 sao.");
        }
        String body = req.body() == null ? "" : req.body().trim();
        if (body.isEmpty()) {
            throw new AppException(HttpStatus.BAD_REQUEST, "REVIEW_BODY_REQUIRED", "Vui lòng nhập nội dung nhận xét.");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Không tìm thấy đơn hàng."));
        if (!order.getUserId().equals(actor.id())) {
            throw new AppException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Chỉ chủ đơn hàng mới được gửi đánh giá cho đơn này.");
        }
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new AppException(
                HttpStatus.BAD_REQUEST,
                "ORDER_NOT_DELIVERED",
                "Chỉ đơn hàng đã giao thành công mới được phép gửi đánh giá."
            );
        }

        OrderItem item = orderItemRepository.findByIdAndOrderId(req.orderItemId(), orderId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "ORDER_ITEM_NOT_FOUND", "Không tìm thấy dòng sản phẩm trong đơn hàng."));

        if (reviewRepository.existsByOrderItemId(item.getId())) {
            throw new AppException(HttpStatus.CONFLICT, "ALREADY_REVIEWED", "Mỗi dòng đơn hàng chỉ được đánh giá một lần.");
        }

        Review saved = reviewRepository.saveAndFlush(new Review(
            item.getId(),
            req.rating().shortValue(),
            body,
            true,
            orderClock.now()
        ));

        return reviewReadRepository.findByIdDetailed(saved.getId())
            .map(ReviewService::toResponse)
            .orElseGet(() -> new ReviewResponse(
                saved.getId(),
                item.getId(),
                order.getId(),
                null,
                actor.id(),
                actor.fullName(),
                item.getSku(),
                item.getConfiguration(),
                saved.getRating().intValue(),
                saved.getBody(),
                saved.isVisible(),
                saved.getCreatedAt()
            ));
    }

    @Transactional(readOnly = true)
    public List<ReviewResponse> listAdminReviews(Long productId, Boolean visible) {
        return reviewReadRepository.findAdminReviews(productId, visible).stream()
            .map(ReviewService::toResponse)
            .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResponse updateReviewVisibility(Long reviewId, boolean visible) {
        Review review = reviewRepository.findById(reviewId)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));
        review.setVisible(visible);
        reviewRepository.saveAndFlush(review);
        return reviewReadRepository.findByIdDetailed(reviewId)
            .map(ReviewService::toResponse)
            .orElseThrow(() -> new AppException(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "Không tìm thấy đánh giá."));
    }

    private static ReviewResponse toResponse(ReviewReadRepository.ReviewDetailRow row) {
        return new ReviewResponse(
            row.id(),
            row.orderItemId(),
            row.orderId(),
            row.productId(),
            row.userId(),
            row.userName(),
            row.sku(),
            row.configuration(),
            row.rating(),
            row.body(),
            row.visible(),
            row.createdAt()
        );
    }
}
