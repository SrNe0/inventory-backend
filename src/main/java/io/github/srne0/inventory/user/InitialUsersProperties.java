package io.github.srne0.inventory.user;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.regex.Pattern;

/**
 * Credenciales de los usuarios iniciales, leídas de variables de entorno. Se validan al arrancar:
 * cada par debe venir completo, el usuario debe cumplir el formato de la API y la contraseña, la política.
 * El operador es opcional. El texto de la contraseña nunca aparece en toString().
 */
@ConfigurationProperties("inventory.initial-users")
public record InitialUsersProperties(String adminUsername, String adminPassword,
                                     String operatorUsername, String operatorPassword) {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{3,50}$");

    public InitialUsersProperties {
        adminUsername = blankToNull(adminUsername);
        adminPassword = blankToNull(adminPassword);
        operatorUsername = blankToNull(operatorUsername);
        operatorPassword = blankToNull(operatorPassword);
        validatePair("INITIAL_ADMIN", adminUsername, adminPassword);
        validatePair("INITIAL_OPERATOR", operatorUsername, operatorPassword);
    }

    public boolean hasAdmin() {
        return adminUsername != null;
    }

    public boolean hasOperator() {
        return operatorUsername != null;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void validatePair(String prefix, String username, String password) {
        if (username == null && password == null) {
            return;
        }
        if (username == null || password == null) {
            throw new IllegalArgumentException(
                    prefix + "_USERNAME y " + prefix + "_PASSWORD deben definirse juntas o ninguna de las dos");
        }
        if (!USERNAME.matcher(username).matches()) {
            throw new IllegalArgumentException(prefix + "_USERNAME debe tener entre 3 y 50 caracteres: letras, números, '.', '_' o '-'");
        }
        String violation = PasswordPolicy.violation(password);
        if (violation != null) {
            throw new IllegalArgumentException(prefix + "_PASSWORD no es válida: " + violation);
        }
    }

    @Override
    public String toString() {
        return "InitialUsersProperties[adminUsername=" + adminUsername + ", operatorUsername=" + operatorUsername
                + ", passwords=***]";
    }
}
