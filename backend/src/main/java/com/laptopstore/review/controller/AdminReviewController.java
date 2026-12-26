package com.laptopstore.review.controller;

import com.laptopstore.order.repository.OrderActorResolver;
import com.laptopstore.review.dto.ReviewResponse;
import com.laptopstore.review.dto.UpdateReviewVisibilityRequest;
import com.laptopstore.review.service.ReviewService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/reviews")
public class AdminReviewController {

    private final ReviewService reviewService;
    private final OrderActorResolver actorResolver;

    public AdminReviewController(ReviewService reviewService, OrderActorResolver actorResolver) {
        this.reviewService = reviewService;
        this.actorResolver = actorResolver;
    }

    @GetMapping
    public List<ReviewResponse> listAdminReviews(
        @RequestParam(name = "productId", required = false) Long productId,
        @RequestParam(name = "visible", required = false) Boolean visible,
        Authentication authentication
    ) {
        actorResolver.requireAdmin(authentication);
        return reviewService.listAdminReviews(productId, visible);
    }

    @PatchMapping("/{reviewId}/visibility")
    public ReviewResponse updateReviewVisibility(
        @PathVariable("reviewId") Long reviewId,
        @RequestBody @Valid UpdateReviewVisibilityRequest request,
        Authentication authentication
    ) {
        actorResolver.requireAdmin(authentication);
        return reviewService.updateReviewVisibility(reviewId, request.visible());
    }
}
