package com.example.demo.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.List;

public final class NotificationModels {

    private NotificationModels() {
    }

    public enum Channel { EMAIL, SMS, PUSH }

    public record Notification(long id, long userId, Channel channel, String title,
                               String message, boolean read, Instant sentAt) {
    }

    public record NotificationRequest(
            long userId,
            Channel channel,
            @NotBlank @Schema(example = "Order shipped") String title,
            @NotBlank String message) {
    }

    public record BroadcastRequest(List<Long> userIds, Channel channel,
                                   @NotBlank String title, @NotBlank String message) {
    }
}
