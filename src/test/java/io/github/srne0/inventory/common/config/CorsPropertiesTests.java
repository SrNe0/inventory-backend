package io.github.srne0.inventory.common.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CorsPropertiesTests {

    @Test
    @DisplayName("sin orígenes (nulo o vacío) no se permite ninguno")
    void noOriginsByDefault() {
        assertThat(new CorsProperties(null).allowedOrigins()).isEmpty();
        assertThat(new CorsProperties(List.of()).allowedOrigins()).isEmpty();
        assertThat(new CorsProperties(List.of("", "   ")).allowedOrigins()).isEmpty();
    }

    @Test
    @DisplayName("acepta orígenes exactos con esquema, servidor y puerto, y recorta los espacios")
    void acceptsExactOrigins() {
        assertThat(new CorsProperties(List.of(" http://localhost:3000 ", "https://app.ejemplo.com")).allowedOrigins())
                .containsExactly("http://localhost:3000", "https://app.ejemplo.com");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"*", "https://*.ejemplo.com", "http://localhost:*"})
    @DisplayName("rechaza cualquier comodín")
    void rejectsWildcards(String origin) {
        assertThatThrownBy(() -> new CorsProperties(List.of(origin)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("no admite comodines");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"https://app.ejemplo.com/", "https://app.ejemplo.com/ruta", "https://app.ejemplo.com?x=1",
            "https://usuario@app.ejemplo.com"})
    @DisplayName("rechaza barra final, ruta, parámetros y usuario: el navegador nunca los envía en el origen")
    void rejectsOriginsWithPathOrExtras(String origin) {
        assertThatThrownBy(() -> new CorsProperties(List.of(origin)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("solo esquema, servidor y puerto");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"localhost:3000", "ftp://ejemplo.com", "app.ejemplo.com", "http://"})
    @DisplayName("rechaza orígenes sin http(s):// o sin servidor")
    void rejectsOriginsWithoutSchemeOrHost(String origin) {
        assertThatThrownBy(() -> new CorsProperties(List.of(origin))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("un solo origen inválido entre varios válidos hace fallar toda la lista")
    void oneBadOriginFailsEverything() {
        assertThatThrownBy(() -> new CorsProperties(List.of("http://localhost:3000", "https://app.ejemplo.com/")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatCode(() -> new CorsProperties(List.of("http://localhost:3000", "https://app.ejemplo.com")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("la variable se lee como lista separada por comas")
    void commaSeparatedValueBindsToAList() {
        new ApplicationContextRunner()
                .withUserConfiguration(CorsConfig.class)
                .withPropertyValues("inventory.security.cors.allowed-origins=http://localhost:3000, https://app.ejemplo.com")
                .run(context -> assertThat(context.getBean(CorsProperties.class).allowedOrigins())
                        .containsExactly("http://localhost:3000", "https://app.ejemplo.com"));
    }

    @Test
    @DisplayName("la aplicación no arranca con un comodín en CORS_ALLOWED_ORIGINS")
    void contextFailsFastWithAWildcard() {
        new ApplicationContextRunner()
                .withUserConfiguration(CorsConfig.class)
                .withPropertyValues("inventory.security.cors.allowed-origins=*")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("con la variable vacía arranca sin ningún origen permitido")
    void emptyVariableMeansNoOrigins() {
        new ApplicationContextRunner()
                .withUserConfiguration(CorsConfig.class)
                .withPropertyValues("inventory.security.cors.allowed-origins=")
                .run(context -> assertThat(context.getBean(CorsProperties.class).allowedOrigins()).isEmpty());
    }
}
