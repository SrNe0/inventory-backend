package io.github.srne0.inventory.common.config;

import io.github.srne0.inventory.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsStringIgnoringCase;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** CORS contra la API real, con dos orígenes permitidos. Sin token en ninguna petición previa. */
@SpringBootTest(properties = "inventory.security.cors.allowed-origins=http://localhost:3000,http://localhost:5173")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CorsAllowedOriginsTests {

    private static final String ALLOWED = "http://localhost:3000";
    private static final String OTHER_ALLOWED = "http://localhost:5173";
    private static final String FOREIGN = "https://sitio-malicioso.example";

    @Autowired
    private MockMvc mockMvc;

    private org.springframework.test.web.servlet.ResultActions preflight(String origin, String method) throws Exception {
        return mockMvc.perform(options("/api/v1/categories")
                .header(HttpHeaders.ORIGIN, origin)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization,content-type"));
    }

    @Test
    @DisplayName("el preflight de un origen permitido se atiende SIN token, con métodos, cabeceras y caché")
    void allowedPreflightNeedsNoToken() throws Exception {
        preflight(ALLOWED, "POST")
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS, containsString("POST")))
                // Spring devuelve las cabeceras pedidas tal como las envió el navegador (en minúsculas).
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS, containsStringIgnoringCase("authorization")))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"))
                .andExpect(header().string(HttpHeaders.VARY, containsString("Origin")));
    }

    @Test
    @DisplayName("el otro origen permitido también funciona y solo se devuelve el suyo, nunca la lista entera")
    void echoesOnlyTheRequestingOrigin() throws Exception {
        preflight(OTHER_ALLOWED, "GET")
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, OTHER_ALLOWED));
    }

    @Test
    @DisplayName("no se permiten credenciales: no hay Access-Control-Allow-Credentials")
    void noCredentials() throws Exception {
        preflight(ALLOWED, "GET")
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    @DisplayName("un origen ajeno recibe 403 y ninguna cabecera CORS")
    void foreignOriginIsRejected() throws Exception {
        preflight(FOREIGN, "POST")
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    @DisplayName("un método no permitido (PATCH) se rechaza aunque el origen sea válido")
    void unlistedMethodIsRejected() throws Exception {
        preflight(ALLOWED, "PATCH").andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("un origen permitido que pide una cabecera no listada se rechaza")
    void unlistedHeaderIsRejected() throws Exception {
        mockMvc.perform(options("/api/v1/categories")
                        .header(HttpHeaders.ORIGIN, ALLOWED)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-cabecera-rara"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("el 401 de un origen permitido lleva cabeceras CORS: el frontend puede leer que su token caducó")
    void unauthorizedResponseCarriesCorsHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/categories").header(HttpHeaders.ORIGIN, ALLOWED))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, containsString("Location")));
    }

    @Test
    @DisplayName("una petición real de un origen ajeno se rechaza")
    void foreignActualRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/categories").header(HttpHeaders.ORIGIN, FOREIGN))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    @DisplayName("sin cabecera Origin (curl, Postman, servidor a servidor) CORS no interviene")
    void requestsWithoutOriginAreUntouched() throws Exception {
        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    @DisplayName("CORS solo se aplica a /api/**: la documentación no devuelve cabeceras CORS")
    void corsOnlyAppliesToTheApi() throws Exception {
        mockMvc.perform(get("/v3/api-docs").header(HttpHeaders.ORIGIN, ALLOWED))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }
}
