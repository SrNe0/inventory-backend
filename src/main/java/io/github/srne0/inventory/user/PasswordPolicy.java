package io.github.srne0.inventory.user;

import java.nio.charset.StandardCharsets;

/**
 * Reglas de las contraseñas nuevas. El máximo se mide en BYTES de UTF-8, no en caracteres:
 * BCrypt solo usa los primeros 72 bytes, y una "ñ" ocupa 2 y un emoji 4.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 12;
    public static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    /** Devuelve el motivo si la contraseña no es válida, o null si lo es. */
    public static String violation(String password) {
        if (password == null || password.isBlank()) {
            return "La contraseña es obligatoria";
        }
        if (password.codePointCount(0, password.length()) < MIN_LENGTH) {
            return "La contraseña debe tener al menos " + MIN_LENGTH + " caracteres";
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return "La contraseña no puede superar los " + MAX_BYTES + " bytes (los caracteres con tilde o emoji ocupan más de uno)";
        }
        return null;
    }

    public static void requireValid(String password) {
        String violation = violation(password);
        if (violation != null) {
            throw new InvalidPasswordException(violation);
        }
    }
}
