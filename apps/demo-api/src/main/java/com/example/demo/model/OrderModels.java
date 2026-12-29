package com.example.demo.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class OrderModels {

    private OrderModels() {
    }

    public enum OrderStatus { CREATED, PAID, SHIPPED, DELIVERED, CANCELLED }

    public record OrderItem(long productId, @Min(1) int quantity, BigDecimal unitPrice) {
    }

    public record Order(long id, long userId, List<OrderItem> items, BigDecimal total,
                        OrderStatus status, Instant createdAt) {
    }

    public record OrderRequest(long userId, @NotEmpty List<@Valid OrderItem> items) {
    }
}
