package io.github.srne0.inventory.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InitialUsersPropertiesTests {

    private static final String PASSWORD = "una-clave-larga-y-correcta";

    @Test
    @DisplayName("sin variables (nulas o en blanco) no hay usuarios iniciales")
    void nothingConfigured() {
        InitialUsersProperties p = new InitialUsersProperties(null, "", "  ", null);
        assertThat(p.hasAdmin()).isFalse();
        assertThat(p.hasOperator()).isFalse();
    }

    @Test
    @DisplayName("el operador es opcional: solo con administrador es válido")
    void operatorIsOptional() {
        InitialUsersProperties p = new InitialUsersProperties("admin", PASSWORD, null, null);
        assertThat(p.hasAdmin()).isTrue();
        assertThat(p.hasOperator()).isFalse();
    }

    @Test
    @DisplayName("recorta espacios del usuario")
    void trimsUsername() {
        assertThat(new InitialUsersProperties(" admin ", PASSWORD, null, null).adminUsername()).isEqualTo("admin");
    }

    @Test
    @DisplayName("un par a medias (usuario sin contraseña o al revés) impide arrancar")
    void halfPairIsRejected() {
        assertThatThrownBy(() -> new InitialUsersProperties("admin", null, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("INITIAL_ADMIN");
        assertThatThrownBy(() -> new InitialUsersProperties(null, PASSWORD, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("INITIAL_ADMIN");
        assertThatThrownBy(() -> new InitialUsersProperties(null, null, "operador", null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("INITIAL_OPERATOR");
    }

    @Test
    @DisplayName("una contraseña débil impide arrancar y el mensaje no la revela")
    void weakPasswordIsRejected() {
        assertThatThrownBy(() -> new InitialUsersProperties("admin", "corta", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("INITIAL_ADMIN_PASSWORD")
                .hasMessageNotContaining("corta");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"ab", "con espacio", "con@arroba", "ñandú"})
    @DisplayName("un usuario con formato inválido impide arrancar")
    void invalidUsernameIsRejected(String username) {
        assertThatThrownBy(() -> new InitialUsersProperties(username, PASSWORD, null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("USERNAME");
    }

    @Test
    @DisplayName("toString no muestra las contraseñas")
    void toStringHidesPasswords() {
        InitialUsersProperties p = new InitialUsersProperties("admin", PASSWORD, "operador", PASSWORD);
        assertThat(p.toString()).doesNotContain(PASSWORD).contains("admin");
        assertThatCode(p::toString).doesNotThrowAnyException();
    }
}
