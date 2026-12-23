package io.github.srne0.inventory.user;

import io.github.srne0.inventory.user.dto.UserCreateRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class UserCreateRequestTests {

    private static final String GOOD_PASSWORD = "una-clave-larga-y-correcta";

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private Map<String, String> errors(String username, String password, Role role) {
        Set<ConstraintViolation<UserCreateRequest>> violations =
                validator.validate(new UserCreateRequest(username, password, role));
        return violations.stream().collect(Collectors.toMap(
                v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage, (a, b) -> a + " | " + b));
    }

    @Test
    @DisplayName("una petición correcta no tiene errores")
    void validRequest() {
        assertThat(errors("ana.perez", GOOD_PASSWORD, Role.OPERATOR)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"ab", "con espacio", "tilde-ñ", "arroba@", "uno/dos", ""})
    @DisplayName("rechaza nombres de usuario fuera de [A-Za-z0-9._-] o de 3 a 50 caracteres")
    void rejectsBadUsernames(String username) {
        assertThat(errors(username, GOOD_PASSWORD, Role.OPERATOR)).containsKey("username");
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @ValueSource(strings = {"abc", "a.b-c_d", "Admin2"})
    @DisplayName("acepta nombres con letras, números, punto, guion y guion bajo")
    void acceptsGoodUsernames(String username) {
        assertThat(errors(username, GOOD_PASSWORD, Role.OPERATOR)).doesNotContainKey("username");
    }

    @Test
    @DisplayName("acepta un nombre de exactamente 50 caracteres y rechaza uno de 51")
    void usernameLengthLimit() {
        assertThat(errors("x".repeat(50), GOOD_PASSWORD, Role.OPERATOR)).doesNotContainKey("username");
        assertThat(errors("x".repeat(51), GOOD_PASSWORD, Role.OPERATOR)).containsKey("username");
    }

    @Test
    @DisplayName("el error de contraseña sale en el campo password con el motivo concreto")
    void passwordErrorsComeByField() {
        assertThat(errors("ana", "corta", Role.OPERATOR).get("password")).contains("al menos 12 caracteres");
        assertThat(errors("ana", "a".repeat(73), Role.OPERATOR).get("password")).contains("72 bytes");
        assertThat(errors("ana", "ñ".repeat(37), Role.OPERATOR).get("password")).contains("72 bytes");
        assertThat(errors("ana", null, Role.OPERATOR).get("password")).contains("obligatoria");
        assertThat(errors("ana", "            ", Role.OPERATOR).get("password")).contains("obligatoria");
    }

    @Test
    @DisplayName("el rol es obligatorio")
    void roleIsRequired() {
        assertThat(errors("ana", GOOD_PASSWORD, null)).containsKey("role");
    }

    @Test
    @DisplayName("toString no incluye la contraseña")
    void toStringHidesThePassword() {
        assertThat(new UserCreateRequest("ana", GOOD_PASSWORD, Role.ADMIN).toString())
                .contains("ana", "ADMIN")
                .doesNotContain(GOOD_PASSWORD);
    }
}
