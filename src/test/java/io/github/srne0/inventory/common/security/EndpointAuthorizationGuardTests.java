package io.github.srne0.inventory.common.security;

import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.auth.AuthController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guardián: cada endpoint de la API tiene que declarar quién puede usarlo.
 *
 * Con anyRequest().authenticated(), un endpoint nuevo SIN anotación quedaría abierto a
 * cualquier usuario autenticado, incluido un operador, y nadie lo notaría. Esta prueba falla
 * en cuanto alguien añade un endpoint y se olvida de @AnyRole o @AdminOnly.
 *
 * Solo comprueba que la regla está DECLARADA; que se CUMPLA lo comprueba la matriz
 * endpoint x rol (por ejemplo, si faltara @EnableMethodSecurity las anotaciones se ignorarían).
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EndpointAuthorizationGuardTests {

    private static final String API_PACKAGE = "io.github.srne0.inventory";

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    @DisplayName("todos los endpoints de la API declaran @AnyRole o @AdminOnly, salvo el login (público)")
    void everyEndpointDeclaresItsAccessRule() {
        List<String> unprotected = handlerMapping.getHandlerMethods().entrySet().stream()
                .filter(entry -> entry.getValue().getBeanType().getName().startsWith(API_PACKAGE))
                .filter(entry -> !isPublicLogin(entry.getValue()))
                .filter(entry -> !AnnotatedElementUtils.hasAnnotation(entry.getValue().getMethod(), PreAuthorize.class))
                .map(entry -> describe(entry))
                .sorted()
                .toList();

        assertThat(unprotected)
                .as("Endpoints sin @AnyRole ni @AdminOnly (quedarían abiertos a cualquier usuario autenticado)")
                .isEmpty();
    }

    @Test
    @DisplayName("la prueba ve los endpoints de verdad: encuentra los de categorías, productos y login")
    void guardActuallyFindsTheEndpoints() {
        List<String> controllers = handlerMapping.getHandlerMethods().values().stream()
                .map(handler -> handler.getBeanType().getSimpleName())
                .filter(name -> name.endsWith("Controller") && !name.equals("BasicErrorController"))
                .distinct()
                .toList();

        assertThat(controllers).contains("CategoryController", "ProductController", "AuthController");
        assertThat(handlerMapping.getHandlerMethods()).hasSizeGreaterThanOrEqualTo(12);
    }

    @Test
    @DisplayName("solo el login queda sin regla de rol, y es público a propósito")
    void onlyLoginIsExempt() {
        List<String> exempt = handlerMapping.getHandlerMethods().values().stream()
                .filter(handler -> handler.getBeanType().getName().startsWith(API_PACKAGE))
                .filter(handler -> !AnnotatedElementUtils.hasAnnotation(handler.getMethod(), PreAuthorize.class))
                .map(handler -> handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName())
                .toList();

        assertThat(exempt).containsExactly("AuthController#login");
    }

    private static boolean isPublicLogin(HandlerMethod handler) {
        return handler.getBeanType().equals(AuthController.class) && handler.getMethod().getName().equals("login");
    }

    private static String describe(Map.Entry<RequestMappingInfo, HandlerMethod> entry) {
        return entry.getKey() + " -> " + entry.getValue().getBeanType().getSimpleName()
                + "#" + entry.getValue().getMethod().getName();
    }
}
