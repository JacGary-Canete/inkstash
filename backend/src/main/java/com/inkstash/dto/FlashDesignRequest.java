package com.inkstash.dto;

import com.inkstash.model.FlashStyle;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record FlashDesignRequest(
        @NotBlank(message = "Title is required")
        @Size(max = 120, message = "Title must be at most 120 characters")
        String title,

        @Size(max = 1000, message = "Description must be at most 1000 characters")
        String description,

        @NotNull(message = "Price is required")
        @DecimalMin(value = "0.01", message = "Price must be greater than 0")
        @Digits(integer = 8, fraction = 2, message = "Price must have at most 8 digits and 2 decimals")
        BigDecimal price,

        @NotNull(message = "Style category is required")
        FlashStyle styleCategory,

        Boolean available
) {}