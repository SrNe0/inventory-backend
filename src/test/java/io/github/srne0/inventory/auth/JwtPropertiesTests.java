package io.github.srne0.inventory.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtPropertiesTests {

    private static String base64OfBytes(int length) {
        return Base64.getEncoder().encodeToString(new byte[length]);
    }

    @Test
    @DisplayName("acepta un secreto de exactamente 32 bytes")
    void acceptsTheMinimum() {
        assertThatCode(() -> new JwtProperties(base64OfBytes(32), 60, "inventory-api")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("rechaza 31 bytes e indica cuántos mide, sin repetir el secreto")
    void rejectsTooShortSecret() {
        String secret = base64OfBytes(31);

        assertThatThrownBy(() -> new JwtProperties(secret, 60, "inventory-api"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("demasiado corto")
                .hasMessageContaining("31 bytes")
                .hasMessageNotContaining(secret);
    }

    @Test
    @DisplayName("rechaza un secreto que no es Base64 sin repetirlo")
    void rejectsNonBase64() {
        assertThatThrownBy(() -> new JwtProperties("esto no es base64 !!!", 60, "inventory-api"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("JWT_SECRET no es Base64 válido");
    }

    @Test
    @DisplayName("rechaza un secreto ausente o en blanco")
    void rejectsMissingSecret() {
        assertThatThrownBy(() -> new JwtProperties(null, 60, "inventory-api"))
                .hasMessageContaining("Falta JWT_SECRET");
        assertThatThrownBy(() -> new JwtProperties("   ", 60, "inventory-api"))
                .hasMessageContaining("Falta JWT_SECRET");
    }

    @Test
    @DisplayName("rechaza una vigencia menor de 1 minuto y un emisor vacío")
    void rejectsInvalidExpirationAndIssuer() {
        assertThatThrownBy(() -> new JwtProperties(base64OfBytes(32), 0, "inventory-api"))
                .hasMessageContaining("JWT_EXPIRATION_MINUTES");
        assertThatThrownBy(() -> new JwtProperties(base64OfBytes(32), 60, " "))
                .hasMessageContaining("emisor");
    }

    @Test
    @DisplayName("toString no incluye el secreto")
    void toStringHidesTheSecret() {
        String secret = base64OfBytes(32);

        assertThat(new JwtProperties(secret, 60, "inventory-api").toString())
                .doesNotContain(secret)
                .contains("secret=***");
    }

    @Test
    @DisplayName("la aplicación no arranca con un secreto corto y el fallo no repite el secreto")
    void contextFailsFastWithoutLeakingTheSecret() {
        String shortSecret = base64OfBytes(8);

        new ApplicationContextRunner()
                .withUserConfiguration(JwtConfig.class)
                .withPropertyValues("inventory.security.jwt.secret=" + shortSecret)
                .run(context -> {
                    assertThat(context).hasFailed();
                    StringWriter trace = new StringWriter();
                    context.getStartupFailure().printStackTrace(new PrintWriter(trace));
                    assertThat(trace.toString()).contains("demasiado corto").doesNotContain(shortSecret);
                });
    }

    @Test
    @DisplayName("la aplicación no arranca sin secreto")
    void contextFailsWithoutSecret() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtConfig.class)
                .run(context -> {
                    assertThat(context).hasFailed();
                    StringWriter trace = new StringWriter();
                    context.getStartupFailure().printStackTrace(new PrintWriter(trace));
                    assertThat(trace.toString()).contains("Falta JWT_SECRET");
                });
    }
}
