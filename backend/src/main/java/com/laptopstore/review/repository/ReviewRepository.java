package com.laptopstore.review.repository;

import com.laptopstore.review.entity.Review;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    boolean existsByOrderItemId(Long orderItemId);

    List<Review> findByOrderItemIdIn(Collection<Long> orderItemIds);
}
