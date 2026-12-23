package io.github.srne0.inventory.user.dto;

import io.github.srne0.inventory.user.Role;
import io.github.srne0.inventory.user.User;

import java.time.Instant;

/** Datos públicos de un usuario. A propósito, no incluye la contraseña ni su hash. */
public record UserResponse(
        Long id,
        String username,
        Role role,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getRole(), user.isActive(),
                user.getCreatedAt(), user.getUpdatedAt());
    }
}
