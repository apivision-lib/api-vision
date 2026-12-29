package com.example.demo.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.List;

public final class ProductModels {

    private ProductModels() {
    }

    public enum Category { ELECTRONICS, BOOKS, CLOTHING, HOME }

    public record Product(long id, String name, String description, Category category,
                          BigDecimal price, int stock, List<String> tags) {
    }

    public record ProductRequest(
            @NotBlank @Schema(example = "Wireless Mouse") String name,
            String description,
            Category category,
            @Positive @Schema(example = "19.99") BigDecimal price,
            @Min(0) int stock,
            List<String> tags) {
    }
}
