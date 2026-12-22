package io.github.srne0.inventory.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTests {

    @Test
    @DisplayName("acepta exactamente 12 caracteres")
    void acceptsTheMinimumLength() {
        assertThat(PasswordPolicy.violation("a".repeat(12))).isNull();
    }

    @Test
    @DisplayName("rechaza 11 caracteres")
    void rejectsOneLessThanTheMinimum() {
        assertThat(PasswordPolicy.violation("a".repeat(11))).contains("al menos 12 caracteres");
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "            "})
    @DisplayName("rechaza nula, vacía o en blanco")
    void rejectsBlank(String password) {
        assertThat(PasswordPolicy.violation(password)).isEqualTo("La contraseña es obligatoria");
    }

    @Test
    @DisplayName("acepta exactamente 72 bytes y rechaza 73")
    void limitIsSeventyTwoBytes() {
        assertThat(PasswordPolicy.violation("a".repeat(72))).isNull();
        assertThat(PasswordPolicy.violation("a".repeat(73))).contains("72 bytes");
    }

    @Test
    @DisplayName("el máximo se mide en bytes, no en caracteres: 37 'ñ' son 37 caracteres pero 74 bytes")
    void limitIsMeasuredInBytes() {
        String thirtySixEnes = "ñ".repeat(36);   // 36 caracteres, 72 bytes
        String thirtySevenEnes = "ñ".repeat(37); // 37 caracteres, 74 bytes

        assertThat(PasswordPolicy.violation(thirtySixEnes)).isNull();
        assertThat(PasswordPolicy.violation(thirtySevenEnes)).contains("72 bytes");
    }

    @Test
    @DisplayName("un emoji cuenta como un carácter para el mínimo pero 4 bytes para el máximo")
    void emojiCountsAsOneCharacterButFourBytes() {
        // 12 emojis: 12 caracteres (cumple el mínimo) pero 48 bytes (cumple el máximo).
        assertThat(PasswordPolicy.violation("😀".repeat(12))).isNull();
        // 19 emojis: 76 bytes.
        assertThat(PasswordPolicy.violation("😀".repeat(19))).contains("72 bytes");
        // 11 emojis son 11 caracteres aunque ocupen 44 bytes.
        assertThat(PasswordPolicy.violation("😀".repeat(11))).contains("al menos 12 caracteres");
    }

    @Test
    @DisplayName("requireValid lanza InvalidPasswordException con el motivo")
    void requireValidThrows() {
        assertThatThrownBy(() -> PasswordPolicy.requireValid("corta"))
                .isInstanceOf(InvalidPasswordException.class)
                .hasMessageContaining("al menos 12 caracteres");
        assertThatCode(() -> PasswordPolicy.requireValid("una-clave-larga-y-correcta")).doesNotThrowAnyException();
    }
}
