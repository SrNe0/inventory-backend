package io.github.srne0.inventory.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Base64;

/**
 * Configuración del JWT. Se valida al arrancar: un secreto débil o mal formado impide
 * iniciar la aplicación en lugar de firmar tokens fáciles de falsificar.
 *
 * @param secret            clave HS256 en Base64 (al menos 256 bits una vez decodificada)
 * @param expirationMinutes minutos de validez del token
 * @param issuer            valor del claim "iss"
 */
@ConfigurationProperties("inventory.security.jwt")
public record JwtProperties(
        String secret,
        @DefaultValue("60") long expirationMinutes,
        @DefaultValue("inventory-api") String issuer
) {

    /** HS256 exige una clave de al menos 256 bits (RFC 7518, sección 3.2). */
    public static final int MIN_SECRET_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException(
                    "Falta JWT_SECRET: define una clave de 256 bits en Base64 (por ejemplo, con: openssl rand -base64 32)");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(secret.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("JWT_SECRET no es Base64 válido");
        }
        if (decoded.length < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("JWT_SECRET es demasiado corto: decodificado mide " + decoded.length
                    + " bytes y HS256 exige al menos " + MIN_SECRET_BYTES);
        }
        if (expirationMinutes < 1) {
            throw new IllegalArgumentException("JWT_EXPIRATION_MINUTES debe ser al menos 1");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("El emisor del JWT no puede estar vacío");
        }
    }

    public byte[] secretBytes() {
        return Base64.getDecoder().decode(secret.trim());
    }

    // El toString automático de un record incluiría el secreto, y acaba en logs.
    @Override
    public String toString() {
        return "JwtProperties[secret=***, expirationMinutes=" + expirationMinutes + ", issuer=" + issuer + "]";
    }
}
