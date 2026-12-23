package io.github.srne0.inventory.auth;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.user.Role;
import io.github.srne0.inventory.user.User;
import io.github.srne0.inventory.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Login y validación del token de punta a punta con PostgreSQL real. Aquí NO se importa la
 * autenticación automática de las demás pruebas: cada petición va con su token real, o sin él.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthIntegrationTests {

    private static final String PASSWORD = "una-clave-larga-y-correcta";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String BASE64_TEST_SECRET = "dGVzdC1vbmx5LXNlY3JldC1uZXZlci11c2UtaXQtMTIzNDU2";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired
    private JwtDecoder decoder;

    @BeforeEach
    void createUsers() {
        users.save(new User("Admin", encoder.encode(PASSWORD), Role.ADMIN));
        users.save(new User("operador", encoder.encode(PASSWORD), Role.OPERATOR));
        User inactive = new User("baja", encoder.encode(PASSWORD), Role.OPERATOR);
        inactive.setActive(false);
        users.save(inactive);
    }

    @AfterEach
    void cleanUp() {
        users.deleteAll();
    }

    private ResultActions login(String username, String password) throws Exception {
        String body = """
                {"username":"%s","password":"%s"}""".formatted(username, password);
        return mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private String tokenOf(String username) throws Exception {
        MvcResult result = login(username, PASSWORD).andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
    }

    private ResultActions categoriesWith(String authorization) throws Exception {
        var request = get("/api/v1/categories");
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        return mockMvc.perform(request);
    }

    private static String signWithTestKey(MacAlgorithm algorithm, Instant expiresAt) {
        byte[] key = Base64.getDecoder().decode(BASE64_TEST_SECRET);
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("inventory-api").subject("Admin")
                .issuedAt(expiresAt.minus(Duration.ofHours(1))).expiresAt(expiresAt).claim("role", "ADMIN").build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(algorithm).build(), claims)).getTokenValue();
    }

    @Test
    @DisplayName("un login correcto devuelve un Bearer de 3600 s con el nombre canónico y el rol")
    void successfulLogin() throws Exception {
        MvcResult result = login("ADMIN", PASSWORD)   // se escribe con otras mayúsculas
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(content().string(not(containsString("$2a$"))))
                .andReturn();

        String token = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
        Jwt jwt = decoder.decode(token);
        assertThat(jwt.getSubject()).isEqualTo("Admin");
        assertThat(jwt.<String>getClaim("role")).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("el token abre la API y sin token la API responde 401 con la cabecera WWW-Authenticate")
    void tokenOpensTheApi() throws Exception {
        categoriesWith("Bearer " + tokenOf("operador")).andExpect(status().isOk());

        categoriesWith(null)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    @DisplayName("el 401 de una ruta protegida es un ProblemDetail y la cabecera solo dice Bearer, sin el motivo")
    void unauthorizedIsAProblemDetail() throws Exception {
        categoriesWith(null)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail", containsString("Autenticación requerida")))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    @DisplayName("sin token, con token alterado y con token caducado el 401 es idéntico y no revela el motivo")
    void everyKindOfBadTokenLooksTheSame() throws Exception {
        String valid = tokenOf("operador");
        String tampered = valid.substring(0, valid.length() - 2) + (valid.endsWith("AA") ? "BB" : "AA");
        String expired = signWithTestKey(MacAlgorithm.HS256,
                Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS));

        String noToken = categoriesWith(null).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        MvcResult invalidResult = categoriesWith("Bearer " + tampered)
                .andExpect(status().isUnauthorized())
                // Es la prueba del DOBLE cableado: sin el entry point dentro de oauth2ResourceServer(...)
                // este cuerpo saldría vacío y la cabecera traería error="invalid_token" con el motivo.
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andReturn();
        MvcResult expiredResult = categoriesWith("Bearer " + expired)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andReturn();

        assertThat(invalidResult.getResponse().getContentAsString(StandardCharsets.UTF_8)).isEqualTo(noToken);
        assertThat(expiredResult.getResponse().getContentAsString(StandardCharsets.UTF_8)).isEqualTo(noToken);
        assertThat(noToken).doesNotContain("expired").doesNotContain("signature").doesNotContain("Jwt");
    }

    @Test
    @DisplayName("un operador con token real recibe 403 al escribir, con un ProblemDetail genérico sin nombrar roles")
    void operatorGets403OnWrite() throws Exception {
        String operator = tokenOf("operador");

        mockMvc.perform(post("/api/v1/categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + operator)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Prohibida\"}"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("No tienes permiso para realizar esta operación"))
                .andExpect(content().string(not(containsString("ADMIN"))))
                .andExpect(content().string(not(containsString("OPERATOR"))));
    }

    @Test
    @DisplayName("el administrador con token real pasa la seguridad (aquí un 400 por cuerpo vacío)")
    void adminPassesSecurity() throws Exception {
        mockMvc.perform(post("/api/v1/categories")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenOf("Admin"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("contraseña incorrecta, usuario inexistente y usuario inactivo responden exactamente lo mismo")
    void everyFailureLooksTheSame() throws Exception {
        String wrongPassword = login("Admin", "contraseña-equivocada").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String unknownUser = login("nadie", PASSWORD).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        // El usuario inactivo escribe su contraseña CORRECTA: aun así no entra, y no se distingue.
        String inactiveUser = login("baja", PASSWORD).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(wrongPassword).contains("Credenciales inválidas");
        assertThat(unknownUser).isEqualTo(wrongPassword);
        assertThat(inactiveUser).isEqualTo(wrongPassword);
    }

    @Test
    @DisplayName("el 401 del login es un ProblemDetail")
    void loginFailureIsAProblemDetail() throws Exception {
        login("Admin", "otra-clave-distinta")
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Credenciales inválidas"));
    }

    @Test
    @DisplayName("una contraseña de más de 72 bytes da 401 y no un error del servidor")
    void longPasswordIsJustWrong() throws Exception {
        login("Admin", "a".repeat(100)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("campos vacíos o demasiado largos dan 400 con el error de cada campo")
    void invalidBodyIsABadRequest() throws Exception {
        mockMvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field",
                        org.hamcrest.Matchers.containsInAnyOrder("username", "password")));

        login("Admin", "a".repeat(129)).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("el login solo existe con POST: un GET no es público y pide autenticación")
    void onlyPostIsPublic() throws Exception {
        mockMvc.perform(get(LOGIN)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("la documentación es pública")
    void documentationIsPublic() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("un token con la firma alterada se rechaza")
    void tamperedSignatureIsRejected() throws Exception {
        String token = tokenOf("operador");
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("AA") ? "BB" : "AA");

        categoriesWith("Bearer " + tampered).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("un token con el rol alterado (operador que se hace administrador) se rechaza")
    void forgedRoleIsRejected() throws Exception {
        String[] parts = tokenOf("operador").split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(
                payload.replace("OPERATOR", "ADMIN").getBytes(StandardCharsets.UTF_8));

        categoriesWith("Bearer " + parts[0] + "." + forged + "." + parts[2]).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("un token caducado se rechaza")
    void expiredTokenIsRejected() throws Exception {
        String expired = signWithTestKey(MacAlgorithm.HS256, Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS));

        categoriesWith("Bearer " + expired).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("el mismo token, aún vigente, sí se acepta (control de la prueba anterior)")
    void validTestKeyTokenIsAccepted() throws Exception {
        String valid = signWithTestKey(MacAlgorithm.HS256, Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS));

        categoriesWith("Bearer " + valid).andExpect(status().isOk());
    }

    @Test
    @DisplayName("un token sin firma (alg none) se rechaza")
    void algNoneIsRejected() throws Exception {
        var b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString(("{\"iss\":\"inventory-api\",\"sub\":\"Admin\",\"role\":\"ADMIN\",\"exp\":"
                + Instant.now().plus(Duration.ofHours(1)).getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));

        categoriesWith("Bearer " + header + "." + payload + ".").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("una cabecera que no es Bearer o un token basura se rechazan")
    void malformedAuthorizationIsRejected() throws Exception {
        categoriesWith("Basic dXNlcjpwYXNz").andExpect(status().isUnauthorized());
        categoriesWith("Bearer esto-no-es-un-jwt").andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("no hay revocación: un token sigue valiendo tras dar de baja al usuario (decisión documentada)")
    void tokenOutlivesDeactivation() throws Exception {
        String token = tokenOf("operador");

        User operator = users.findByUsernameIgnoreCase("operador").orElseThrow();
        operator.setActive(false);
        users.save(operator);

        // El login ya no funciona...
        login("operador", PASSWORD).andExpect(status().isUnauthorized());
        // ...pero el token emitido antes sigue siendo válido hasta que caduque.
        categoriesWith("Bearer " + token).andExpect(status().isOk());
    }
}
