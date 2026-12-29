package com.example.demo.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;

public final class PaymentModels {

    private PaymentModels() {
    }

    public enum Method { CARD, UPI, NET_BANKING, WALLET }

    public enum PaymentStatus { PENDING, CAPTURED, REFUNDED, FAILED }

    public record Payment(long id, long orderId, BigDecimal amount, String currency,
                          Method method, PaymentStatus status, Instant createdAt) {
    }

    public record PaymentRequest(
            long orderId,
            @Positive @Schema(example = "49.50") BigDecimal amount,
            @Schema(example = "USD") String currency,
            Method method) {
    }
}
