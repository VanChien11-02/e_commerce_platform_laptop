package com.laptopstore.review.controller;

import com.laptopstore.order.repository.OrderActor;
import com.laptopstore.order.repository.OrderActorResolver;
import com.laptopstore.review.dto.CreateReviewRequest;
import com.laptopstore.review.dto.ProductReviewSummaryResponse;
import com.laptopstore.review.dto.ReviewResponse;
import com.laptopstore.review.service.ReviewService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class ReviewController {

    private final ReviewService reviewService;
    private final OrderActorResolver actorResolver;

    public ReviewController(ReviewService reviewService, OrderActorResolver actorResolver) {
        this.reviewService = reviewService;
        this.actorResolver = actorResolver;
    }

    @GetMapping("/products/{productId}/reviews")
    public List<ReviewResponse> listProductReviews(@PathVariable("productId") Long productId) {
        return reviewService.listProductReviews(productId);
    }

    @GetMapping("/products/{productId}/reviews/summary")
    public ProductReviewSummaryResponse getProductReviewSummary(@PathVariable("productId") Long productId) {
        return reviewService.getProductReviewSummary(productId);
    }

    @GetMapping("/orders/{orderId}/reviews")
    public List<ReviewResponse> listOrderReviews(
        @PathVariable("orderId") Long orderId,
        Authentication authentication
    ) {
        OrderActor actor = actorResolver.resolve(authentication);
        return reviewService.listOrderReviews(orderId, actor);
    }

    @PostMapping("/orders/{orderId}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse createReview(
        @PathVariable("orderId") Long orderId,
        @RequestBody @Valid CreateReviewRequest request,
        Authentication authentication
    ) {
        OrderActor actor = actorResolver.resolve(authentication);
        return reviewService.createReview(orderId, actor, request);
    }
}
