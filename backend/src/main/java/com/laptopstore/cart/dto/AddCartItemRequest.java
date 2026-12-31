package com.laptopstore.cart.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record AddCartItemRequest(
    @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeLong.class) Long variantId,
    @NotNull @Positive @JsonDeserialize(using = CartJsonNumbers.WholeInteger.class) Integer quantity
) {}
