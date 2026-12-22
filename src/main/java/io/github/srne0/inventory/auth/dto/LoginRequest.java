package io.github.srne0.inventory.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Credenciales de acceso. Aquí NO se aplica la política de contraseñas (mínimo de 12): esa
 * es para crearlas, y comprobar una contraseña antigua no debe dar pistas sobre las reglas.
 */
public record LoginRequest(
        @NotBlank(message = "El usuario es obligatorio")
        @Size(max = 50, message = "El usuario no puede superar los {max} caracteres")
        String username,

        // El tope evita procesar cuerpos enormes; BCrypt solo mira los primeros 72 bytes.
        @NotBlank(message = "La contraseña es obligatoria")
        @Size(max = 128, message = "La contraseña no puede superar los {max} caracteres")
        String password
) {

    // El toString automático de un record incluiría la contraseña y acaba en logs.
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=***]";
    }
}
