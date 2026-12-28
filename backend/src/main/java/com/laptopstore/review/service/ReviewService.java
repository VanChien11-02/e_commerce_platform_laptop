package com.laptopstore.review.service;

import com.laptopstore.common.exception.AppException;
import com.laptopstore.order.entity.Order;
import com.laptopstore.order.entity.OrderItem;
import com.laptopstore.order.entity.OrderStatus;
import com.laptopstore.order.exception.OrderErrorCode;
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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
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
    public List<PublicReviewResponse> listProductReviews(Long productId) {
        return reviewReadRepository.findVisibleByProductId(productId).stream()
            .map(ReviewService::toPublicResponse)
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
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        if (!actor.isAdmin() && !order.getUserId().equals(actor.id())) {
            throw new AppException(ReviewErrorCode.REVIEW_ACCESS_DENIED);
        }
        return reviewReadRepository.findByOrderId(orderId).stream()
            .map(ReviewService::toResponse)
            .toList();
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ReviewResponse createReview(Long orderId, OrderActor actor, CreateReviewRequest req) {
        if (req == null || req.orderItemId() == null || req.rating() == null) {
            throw new AppException(ReviewErrorCode.INVALID_REVIEW);
        }
        if (req.rating() < 1 || req.rating() > 5) {
            throw ReviewErrorCode.INVALID_RATING.forField("rating");
        }
        String body = req.body() == null ? "" : req.body().trim();
        if (body.isEmpty()) {
            throw ReviewErrorCode.REVIEW_BODY_REQUIRED.forField("body");
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new AppException(OrderErrorCode.ORDER_NOT_FOUND));
        if (!order.getUserId().equals(actor.id())) {
            throw new AppException(ReviewErrorCode.REVIEW_ACCESS_DENIED);
        }
        if (order.getStatus() != OrderStatus.DELIVERED) {
            throw new AppException(ReviewErrorCode.ORDER_NOT_DELIVERED);
        }

        OrderItem item = orderItemRepository.findByIdAndOrderId(req.orderItemId(), orderId)
            .orElseThrow(() -> new AppException(ReviewErrorCode.ORDER_ITEM_NOT_FOUND));

        if (reviewRepository.existsByOrderItemId(item.getId())) {
            throw new AppException(ReviewErrorCode.ALREADY_REVIEWED);
        }

        Review saved;
        try {
            saved = reviewRepository.saveAndFlush(new Review(
                item.getId(),
                req.rating().shortValue(),
                body,
                true,
                orderClock.now()
            ));
        } catch (DataIntegrityViolationException failure) {
            if (failure.getCause() instanceof ConstraintViolationException violation
                    && "23505".equals(violation.getSQLState())
                    && "reviews_order_item_id_key".equals(violation.getConstraintName())) {
                throw new AppException(ReviewErrorCode.ALREADY_REVIEWED, failure);
            }
            throw failure;
        }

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
            .orElseThrow(() -> new AppException(ReviewErrorCode.REVIEW_NOT_FOUND));
        review.setVisible(visible);
        reviewRepository.saveAndFlush(review);
        return reviewReadRepository.findByIdDetailed(reviewId)
            .map(ReviewService::toResponse)
            .orElseThrow(() -> new AppException(ReviewErrorCode.REVIEW_NOT_FOUND));
    }

    private static PublicReviewResponse toPublicResponse(ReviewReadRepository.ReviewDetailRow row) {
        return new PublicReviewResponse(
            row.id(),
            row.userName(),
            row.sku(),
            row.configuration(),
            row.rating(),
            row.body(),
            row.createdAt()
        );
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
