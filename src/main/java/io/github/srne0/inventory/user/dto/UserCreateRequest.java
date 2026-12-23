package io.github.srne0.inventory.user.dto;

import io.github.srne0.inventory.user.Role;
import io.github.srne0.inventory.user.ValidPassword;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserCreateRequest(
        @Schema(description = "Letras, números, punto, guion y guion bajo; de 3 a 50 caracteres. Único sin distinguir mayúsculas",
                example = "ana.perez")
        @NotBlank(message = "El nombre de usuario es obligatorio")
        @Size(min = 3, max = 50, message = "El nombre de usuario debe tener entre {min} y {max} caracteres")
        @Pattern(regexp = "^[A-Za-z0-9._-]*$",
                message = "El nombre de usuario solo puede contener letras, números, punto, guion y guion bajo")
        String username,

        @Schema(description = "Mínimo 12 caracteres y máximo 72 bytes en UTF-8", accessMode = Schema.AccessMode.WRITE_ONLY)
        @ValidPassword
        String password,

        @NotNull(message = "El rol es obligatorio")
        Role role
) {

    // El toString automático de un record incluiría la contraseña y acaba en logs.
    @Override
    public String toString() {
        return "UserCreateRequest[username=" + username + ", password=***, role=" + role + "]";
    }
}
