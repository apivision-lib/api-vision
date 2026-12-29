package com.example.demo.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.time.Instant;

public final class UserModels {

    private UserModels() {
    }

    public enum Role { ADMIN, EDITOR, VIEWER }

    public record Address(String street, String city, String country, String zip) {
    }

    public record User(long id, String name, String email, Role role, boolean active,
                       Address address, Instant createdAt) {
    }

    public record UserRequest(
            @NotBlank @Schema(example = "Asha Rao") String name,
            @NotBlank @Email @Schema(example = "asha@example.com") String email,
            @Schema(defaultValue = "VIEWER") Role role,
            Address address) {
    }
}
