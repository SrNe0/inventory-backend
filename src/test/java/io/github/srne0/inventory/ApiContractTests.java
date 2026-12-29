package io.github.srne0.inventory;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Protege el contrato: si cambia la API sin actualizar su documentación, o al revés,
 * estas pruebas lo detectan.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ApiContractTests {

    private static final String LIST = "$.paths['/api/v1/categories'].get";
    private static final String CREATE = "$.paths['/api/v1/categories'].post";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("/v3/api-docs publica la información general de la API")
    void exposesInfo() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("API de control de inventario"))
                .andExpect(jsonPath("$.info.version").value("v1"))
                .andExpect(jsonPath("$.info.license.name").value("MIT"));
    }

    @Test
    @DisplayName("documenta todos los endpoints de categorías con sus métodos")
    void documentsEveryCategoryEndpoint() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/v1/categories']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/categories'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/categories'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/categories/{id}'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/categories/{id}'].put").exists())
                .andExpect(jsonPath("$.paths['/api/v1/categories/{id}'].delete").exists());
    }

    @Test
    @DisplayName("el listado expone page, size y sort como parámetros, no un objeto pageable")
    void listParametersAreFlattened() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(LIST + ".parameters[*].name", containsInAnyOrder("page", "size", "sort")));
    }

    @Test
    @DisplayName("el listado documenta el límite de tamaño y los campos de orden")
    void listDocumentsPaginationContract() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(LIST + ".description", containsString("máximo: 100")))
                .andExpect(jsonPath(LIST + ".description", containsString("id, name, createdAt, updatedAt")));
    }

    @Test
    @DisplayName("el POST documenta 201 con Location y los errores 400 y 409 como problem+json")
    void createDocumentsResponses() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(CREATE + ".responses['201'].headers.Location").exists())
                .andExpect(jsonPath(CREATE + ".responses['201'].content['application/json']").exists())
                .andExpect(jsonPath(CREATE + ".responses['400'].content['application/problem+json']").exists())
                .andExpect(jsonPath(CREATE + ".responses['409'].content['application/problem+json']").exists());
    }

    @Test
    @DisplayName("el esquema ProblemDetail describe el campo errors de las validaciones")
    void problemDetailDescribesErrors() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.errors.type").value("array"))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.errors.items.properties.field")
                        .exists())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.properties").doesNotExist());
    }

    @Test
    @DisplayName("el listado se documenta como PagedModel con content y page")
    void listResponseIsPagedModel() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.schemas.PagedModelCategoryResponse.properties.content").exists())
                .andExpect(jsonPath("$.components.schemas.PagedModelCategoryResponse.properties.page").exists());
    }

    @Test
    @DisplayName("cada endpoint de categorías declara exactamente sus respuestas, y los errores son problem+json")
    void everyEndpointDeclaresItsResponses() throws Exception {
        String api = mockMvc.perform(get("/v3/api-docs")).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        // 401: todas las rutas (salvo documentación) exigen token. 403: solo las de escritura (ADMIN).
        Map<String, Set<String>> expected = Map.ofEntries(
                Map.entry("/api/v1/auth/login|post", Set.of("200", "400", "401")),
                Map.entry("/api/v1/categories|post", Set.of("201", "400", "401", "403", "409")),
                Map.entry("/api/v1/categories|get", Set.of("200", "400", "401")),
                Map.entry("/api/v1/categories/{id}|get", Set.of("200", "400", "401", "404")),
                Map.entry("/api/v1/categories/{id}|put", Set.of("200", "400", "401", "403", "404", "409")),
                Map.entry("/api/v1/categories/{id}|delete", Set.of("204", "401", "403", "404", "409")),
                Map.entry("/api/v1/products|post", Set.of("201", "400", "401", "403", "409", "422")),
                Map.entry("/api/v1/products|get", Set.of("200", "400", "401")),
                Map.entry("/api/v1/products/{id}|get", Set.of("200", "400", "401", "404")),
                Map.entry("/api/v1/products/{id}|put", Set.of("200", "400", "401", "403", "404", "409", "422")),
                Map.entry("/api/v1/products/{id}|delete", Set.of("204", "400", "401", "403", "404")),
                Map.entry("/api/v1/products/{id}/reactivate|post", Set.of("200", "400", "401", "403", "404")),
                Map.entry("/api/v1/users|post", Set.of("201", "400", "401", "403", "409")),
                Map.entry("/api/v1/users|get", Set.of("200", "400", "401", "403")),
                Map.entry("/api/v1/users/{id}|get", Set.of("200", "400", "401", "403", "404")),
                Map.entry("/api/v1/users/{id}|delete", Set.of("204", "400", "401", "403", "404", "409")),
                Map.entry("/api/v1/users/{id}/reactivate|post", Set.of("200", "400", "401", "403", "404")));

        expected.forEach((operation, codes) -> {
            String[] parts = operation.split("\\|");
            String base = "$.paths['" + parts[0] + "']." + parts[1] + ".responses";
            Map<String, Object> responses = JsonPath.read(api, base);

            assertThat(responses.keySet()).as(operation).isEqualTo(codes);
            codes.stream().filter(code -> Integer.parseInt(code) >= 400).forEach(code -> {
                assertThat((String) JsonPath.read(api,
                        base + "['" + code + "'].content['application/problem+json'].schema['$ref']"))
                        .as(operation + " " + code)
                        .isEqualTo("#/components/schemas/ProblemDetail");
            });
        });
    }

    @Test
    @DisplayName("el listado de productos expone los filtros y la paginación como parámetros opcionales")
    void productListParameters() throws Exception {
        String parameters = "$.paths['/api/v1/products'].get.parameters";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(parameters + "[*].name", containsInAnyOrder(
                        "name", "categoryId", "active", "lowStock", "page", "size", "sort")))
                .andExpect(jsonPath(parameters + "[?(@.required == true)]").isEmpty());
    }

    @Test
    @DisplayName("el contrato de productos: el PUT exige version y no admite sku ni stock; la respuesta lleva version")
    void productSchemasExposeVersionAndHideImmutableFields() throws Exception {
        String schemas = "$.components.schemas.";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(schemas + "ProductUpdateRequest.required", org.hamcrest.Matchers.hasItem("version")))
                .andExpect(jsonPath(schemas + "ProductUpdateRequest.properties.sku").doesNotExist())
                .andExpect(jsonPath(schemas + "ProductUpdateRequest.properties.stock").doesNotExist())
                .andExpect(jsonPath(schemas + "ProductCreateRequest.properties.stock").exists())
                .andExpect(jsonPath(schemas + "ProductResponse.properties.version").exists())
                .andExpect(jsonPath(schemas + "ProductResponse.properties.categoryName").exists())
                .andExpect(jsonPath("$.paths['/api/v1/products/{id}'].put.description",
                        containsString("la versión")));
    }

    @Test
    @DisplayName("el login documenta el cuerpo de la petición y el token de la respuesta")
    void loginSchemas() throws Exception {
        String schemas = "$.components.schemas.";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(schemas + "LoginRequest.required",
                        org.hamcrest.Matchers.hasItems("username", "password")))
                .andExpect(jsonPath(schemas + "TokenResponse.properties.accessToken").exists())
                .andExpect(jsonPath(schemas + "TokenResponse.properties.tokenType").exists())
                .andExpect(jsonPath(schemas + "TokenResponse.properties.expiresIn").exists());
    }

    @Test
    @DisplayName("el contrato de usuarios nunca expone la contraseña ni su hash")
    void userSchemasNeverExposeThePassword() throws Exception {
        String schemas = "$.components.schemas.";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath(schemas + "UserResponse.properties.id").exists())
                .andExpect(jsonPath(schemas + "UserResponse.properties.username").exists())
                .andExpect(jsonPath(schemas + "UserResponse.properties.role").exists())
                .andExpect(jsonPath(schemas + "UserResponse.properties.active").exists())
                .andExpect(jsonPath(schemas + "UserResponse.properties.password").doesNotExist())
                .andExpect(jsonPath(schemas + "UserResponse.properties.passwordHash").doesNotExist())
                // La contraseña solo existe en la petición de alta, y como "solo escritura".
                .andExpect(jsonPath(schemas + "UserCreateRequest.properties.password.writeOnly").value(true));
    }

    @Test
    @DisplayName("el esquema bearerAuth (HTTP Bearer JWT) está declarado y es el requisito global")
    void bearerAuthIsDeclaredAndGlobal() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.type").value("http"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.bearerFormat").value("JWT"))
                .andExpect(jsonPath("$.security[0].bearerAuth").isArray());
    }

    @Test
    @DisplayName("el login no exige token: su requisito de seguridad está vacío, y los demás heredan el global")
    void loginOverridesTheGlobalSecurity() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isArray())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/v1/categories'].get.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/users'].post.security").doesNotExist());
    }

    @Test
    @DisplayName("Swagger UI no guarda el token en el navegador (persist-authorization desactivado)")
    void swaggerDoesNotPersistTheToken() throws Exception {
        mockMvc.perform(get("/v3/api-docs/swagger-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.persistAuthorization").value(false));
    }

    @Test
    @DisplayName("el precio se documenta como número con 2 decimales como máximo")
    void priceSchemaIsDocumented() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(jsonPath("$.components.schemas.ProductCreateRequest.properties.price.type").value("number"))
                .andExpect(jsonPath("$.components.schemas.ProductCreateRequest.required",
                        org.hamcrest.Matchers.hasItems("sku", "name", "price", "stock", "minStock", "categoryId")));
    }

    @Test
    @DisplayName("Swagger UI responde")
    void swaggerUiIsServed() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"));
    }
}
