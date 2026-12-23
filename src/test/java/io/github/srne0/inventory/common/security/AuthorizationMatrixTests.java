package io.github.srne0.inventory.common.security;

import io.github.srne0.inventory.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Matriz endpoint x rol contra la API real. Es la prueba que demuestra que las reglas se
 * CUMPLEN (la guardiana solo comprueba que están declaradas).
 *
 * No hace falta que las peticiones sean válidas: el rechazo por falta de permiso ocurre ANTES
 * de llegar al controlador, y para quien sí puede, cualquier respuesta que no sea 401 ni 403
 * (un 400 por cuerpo vacío o un 404 por id inexistente) demuestra que pasó la seguridad.
 * Así la prueba no crea ni modifica ningún dato.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthorizationMatrixTests {

    private static final long MISSING = 999_999L;

    // Cuerpos VÁLIDOS: solo se envían a quien no tiene permiso (se rechaza antes de ejecutar nada,
    // así que no se crea ningún dato). A los administradores se les manda "{}", que da 400.
    private static final String PRODUCT_BODY =
            "{\"sku\":\"MX-1\",\"name\":\"M\",\"price\":1,\"stock\":1,\"minStock\":0,\"categoryId\":1}";
    private static final String USER_BODY =
            "{\"username\":\"matriz.user\",\"password\":\"una-clave-larga-y-correcta\",\"role\":\"OPERATOR\"}";
    private static final String PRODUCT_UPDATE_BODY =
            "{\"name\":\"M\",\"price\":1,\"minStock\":0,\"categoryId\":1,\"version\":0}";

    private record Endpoint(HttpMethod method, String path, boolean adminOnly, String validBody) {
        @Override
        public String toString() {
            return method + " " + path;
        }
    }

    private static final List<Endpoint> ENDPOINTS = List.of(
            new Endpoint(HttpMethod.GET, "/api/v1/categories", false, null),
            new Endpoint(HttpMethod.GET, "/api/v1/categories/" + MISSING, false, null),
            new Endpoint(HttpMethod.POST, "/api/v1/categories", true, "{\"name\":\"Matriz\"}"),
            new Endpoint(HttpMethod.PUT, "/api/v1/categories/" + MISSING, true, "{\"name\":\"Matriz\"}"),
            new Endpoint(HttpMethod.DELETE, "/api/v1/categories/" + MISSING, true, null),
            new Endpoint(HttpMethod.GET, "/api/v1/products", false, null),
            new Endpoint(HttpMethod.GET, "/api/v1/products/" + MISSING, false, null),
            new Endpoint(HttpMethod.POST, "/api/v1/products", true, PRODUCT_BODY),
            new Endpoint(HttpMethod.PUT, "/api/v1/products/" + MISSING, true, PRODUCT_UPDATE_BODY),
            new Endpoint(HttpMethod.DELETE, "/api/v1/products/" + MISSING, true, null),
            new Endpoint(HttpMethod.POST, "/api/v1/products/" + MISSING + "/reactivate", true, null),
            // Los usuarios son solo de administrador, también para consultar.
            new Endpoint(HttpMethod.GET, "/api/v1/users", true, null),
            new Endpoint(HttpMethod.GET, "/api/v1/users/" + MISSING, true, null),
            new Endpoint(HttpMethod.POST, "/api/v1/users", true, USER_BODY),
            new Endpoint(HttpMethod.DELETE, "/api/v1/users/" + MISSING, true, null),
            new Endpoint(HttpMethod.POST, "/api/v1/users/" + MISSING + "/reactivate", true, null));

    @Autowired
    private MockMvc mockMvc;

    private static Stream<Arguments> endpoints() {
        return ENDPOINTS.stream().map(Arguments::of);
    }

    private int statusOf(Endpoint endpoint, RequestPostProcessor identity, String body) throws Exception {
        MockHttpServletRequestBuilder request = request(endpoint.method(), endpoint.path())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
        if (identity != null) {
            request.with(identity);
        }
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }

    private static String validBodyOrEmpty(Endpoint endpoint) {
        return endpoint.validBody() != null ? endpoint.validBody() : "{}";
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("sin token: 401 en todos los endpoints")
    void anonymousGets401(Endpoint endpoint) throws Exception {
        assertThat(statusOf(endpoint, null, "{}")).isEqualTo(401);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("OPERATOR: puede leer categorías y productos y recibe 403 en todo lo que es solo de administrador")
    void operatorOnlyReadsCatalog(Endpoint endpoint) throws Exception {
        int status = statusOf(endpoint, user("operador").roles("OPERATOR"), validBodyOrEmpty(endpoint));

        if (endpoint.adminOnly()) {
            assertThat(status).as("operación de administrador como OPERATOR").isEqualTo(403);
        } else {
            assertThat(status).as("lectura del catálogo como OPERATOR").isNotIn(401, 403);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("ADMIN: puede todo (nunca 401 ni 403)")
    void adminCanDoEverything(Endpoint endpoint) throws Exception {
        assertThat(statusOf(endpoint, user("admin").roles("ADMIN"), "{}")).isNotIn(401, 403);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endpoints")
    @DisplayName("un usuario autenticado sin ningún rol conocido no puede usar nada")
    void userWithoutRoleGets403(Endpoint endpoint) throws Exception {
        assertThat(statusOf(endpoint, user("intruso").roles("INVITADO"), validBodyOrEmpty(endpoint))).isEqualTo(403);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("LIMITACIÓN CONOCIDA: con un cuerpo inválido, un operador recibe 400 antes que 403")
    void validationRunsBeforeMethodSecurity() throws Exception {
        // @Valid se resuelve al preparar los argumentos del controlador; @PreAuthorize intercepta
        // la invocación, que viene después. La operación nunca se ejecuta (no hay riesgo de
        // modificar datos), pero un usuario sin permiso ve los errores de validación de esa ruta.
        Endpoint createCategory = ENDPOINTS.get(2);

        assertThat(statusOf(createCategory, user("operador").roles("OPERATOR"), "{}")).isEqualTo(400);
        assertThat(statusOf(createCategory, user("operador").roles("OPERATOR"), "{\"name\":\"Matriz\"}")).isEqualTo(403);
    }
}
