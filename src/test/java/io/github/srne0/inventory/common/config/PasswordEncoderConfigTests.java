package io.github.srne0.inventory.common.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordEncoderConfigTests {

    private final PasswordEncoder encoder = new PasswordEncoderConfig().passwordEncoder();

    @Test
    @DisplayName("el hash no es la contraseña, mide 60 caracteres y usa BCrypt con coste 10")
    void hashShape() {
        String hash = encoder.encode("una-clave-larga-y-correcta");

        assertThat(hash).isNotEqualTo("una-clave-larga-y-correcta");
        assertThat(hash).hasSize(60).startsWith("$2a$10$");
    }

    @Test
    @DisplayName("el hash cabe en la columna password_hash (100)")
    void hashFitsTheColumn() {
        assertThat(encoder.encode("una-clave-larga-y-correcta").length()).isLessThanOrEqualTo(100);
    }

    @Test
    @DisplayName("la sal es aleatoria: la misma contraseña da hashes distintos, y ambos verifican")
    void saltMakesHashesDifferent() {
        String first = encoder.encode("una-clave-larga-y-correcta");
        String second = encoder.encode("una-clave-larga-y-correcta");

        assertThat(first).isNotEqualTo(second);
        assertThat(encoder.matches("una-clave-larga-y-correcta", first)).isTrue();
        assertThat(encoder.matches("una-clave-larga-y-correcta", second)).isTrue();
    }

    @Test
    @DisplayName("matches distingue contraseñas distintas y mayúsculas")
    void matchesIsExact() {
        String hash = encoder.encode("una-clave-larga-y-correcta");

        assertThat(encoder.matches("una-clave-larga-y-correcta", hash)).isTrue();
        assertThat(encoder.matches("Una-clave-larga-y-correcta", hash)).isFalse();
        assertThat(encoder.matches("otra-clave-distinta", hash)).isFalse();
    }

    @Test
    @DisplayName("encode falla con más de 72 bytes: por eso PasswordPolicy filtra antes de cifrar")
    void encodeRejectsMoreThanSeventyTwoBytes() {
        assertThat(encoder.encode("a".repeat(72))).hasSize(60);

        assertThatThrownBy(() -> encoder.encode("a".repeat(73)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("72 bytes");
    }

    @Test
    @DisplayName("matches con una contraseña larga devuelve false en lugar de lanzar: el login no se rompe")
    void matchesDoesNotThrowWithLongInput() {
        String hash = encoder.encode("una-clave-larga-y-correcta");

        assertThat(encoder.matches("a".repeat(200), hash)).isFalse();
    }
}
