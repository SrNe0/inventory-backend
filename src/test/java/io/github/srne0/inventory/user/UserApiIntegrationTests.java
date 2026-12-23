package io.github.srne0.inventory.user;

import com.jayway.jsonpath.JsonPath;
import io.github.srne0.inventory.TestcontainersConfiguration;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Gestión de usuarios de punta a punta: con tokens reales y PostgreSQL real. El usuario creado
 * por la API inicia sesión de verdad, que es lo que demuestra que el alta funciona.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserApiIntegrationTests {

    private static final String PASSWORD = "una-clave-larga-y-correcta";
    private static final String USERS = "/api/v1/users";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private PasswordEncoder encoder;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        users.save(new User("Admin", encoder.encode(PASSWORD), Role.ADMIN));
        users.save(new User("operador", encoder.encode(PASSWORD), Role.OPERATOR));
    }

    @AfterEach
    void cleanUp() {
        users.deleteAll();
    }

    private ResultActions login(String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)));
    }

    private String tokenOf(String username, String password) throws Exception {
        MvcResult result = login(username, password).andExpect(status().isOk()).andReturn();
        return "Bearer " + JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
    }

    private String adminToken() throws Exception {
        return tokenOf("Admin", PASSWORD);
    }

    private ResultActions createUser(String token, String username, String role) throws Exception {
        return mockMvc.perform(post(USERS).header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"%s\",\"password\":\"%s\",\"role\":\"%s\"}".formatted(username, PASSWORD, role)));
    }

    private long idOf(String username) {
        return users.findByUsernameIgnoreCase(username).orElseThrow().getId();
    }

    @Test
    @DisplayName("el administrador crea un usuario, no se devuelve la contraseña y en la base solo hay el hash")
    void adminCreatesAUser() throws Exception {
        createUser(adminToken(), "ana.perez", "OPERATOR")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("ana.perez"))
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString(PASSWORD))))
                .andExpect(content().string(not(containsString("$2a$"))));

        String stored = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE username = 'ana.perez'", String.class);
        assertThat(stored).startsWith("$2a$10$").isNotEqualTo(PASSWORD);
    }

    @Test
    @DisplayName("el usuario creado por la API puede iniciar sesión, y como operador no puede escribir en el catálogo")
    void createdUserCanLogInWithItsRole() throws Exception {
        createUser(adminToken(), "ana.perez", "OPERATOR").andExpect(status().isCreated());

        String token = tokenOf("ANA.PEREZ", PASSWORD);   // el nombre no distingue mayúsculas

        mockMvc.perform(get("/api/v1/categories").header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/categories").header(HttpHeaders.AUTHORIZATION, token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Prohibida\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ni el listado ni la consulta devuelven jamás contraseñas ni hashes")
    void readsNeverExposeSecrets() throws Exception {
        String token = adminToken();

        mockMvc.perform(get(USERS).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$..password").doesNotExist())
                .andExpect(jsonPath("$..passwordHash").doesNotExist())
                .andExpect(content().string(not(containsString("$2a$"))));
        mockMvc.perform(get(USERS + "/" + idOf("operador")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("operador"))
                .andExpect(content().string(not(containsString("$2a$"))));
    }

    @Test
    @DisplayName("ordenar por passwordHash o por otro campo no permitido da 400")
    void sortWhitelist() throws Exception {
        String token = adminToken();

        mockMvc.perform(get(USERS).param("sort", "passwordHash").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("createdAt, id, role, updatedAt, username")));
        mockMvc.perform(get(USERS).param("sort", "password_hash").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get(USERS).param("sort", "username,desc").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("operador"));
    }

    @Test
    @DisplayName("el nombre es único sin distinguir mayúsculas y la contraseña corta se rechaza por campo")
    void duplicatesAndPasswordRules() throws Exception {
        String token = adminToken();

        createUser(token, "ADMIN", "ADMIN").andExpect(status().isConflict());
        createUser(token, "operador", "OPERATOR").andExpect(status().isConflict());

        mockMvc.perform(post(USERS).header(HttpHeaders.AUTHORIZATION, token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nueva\",\"password\":\"corta\",\"role\":\"OPERATOR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("password")));
        assertThat(users.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("dar de baja impide iniciar sesión, es idempotente y reactivar lo devuelve")
    void deactivateAndReactivate() throws Exception {
        String token = adminToken();
        long id = idOf("operador");

        mockMvc.perform(delete(USERS + "/" + id).header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isNoContent());
        mockMvc.perform(delete(USERS + "/" + id).header(HttpHeaders.AUTHORIZATION, token)).andExpect(status().isNoContent());
        login("operador", PASSWORD).andExpect(status().isUnauthorized());

        mockMvc.perform(post(USERS + "/" + id + "/reactivate").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
        login("operador", PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("no se puede dar de baja al último administrador, ni siquiera a uno mismo")
    void lastAdminIsProtected() throws Exception {
        String token = adminToken();

        mockMvc.perform(delete(USERS + "/" + idOf("Admin")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("último administrador")));
        assertThat(users.findByUsernameIgnoreCase("Admin").orElseThrow().isActive()).isTrue();
    }

    @Test
    @DisplayName("con dos administradores se puede dar de baja a uno, y el que queda ya es el último")
    void secondAdminCanBeDeactivatedButThenTheLastIsProtected() throws Exception {
        createUser(adminToken(), "segundo", "ADMIN").andExpect(status().isCreated());
        String token = adminToken();

        mockMvc.perform(delete(USERS + "/" + idOf("segundo")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete(USERS + "/" + idOf("Admin")).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("dar de baja a un operador no está sujeto a la regla del último administrador")
    void operatorCanAlwaysBeDeactivated() throws Exception {
        mockMvc.perform(delete(USERS + "/" + idOf("operador")).header(HttpHeaders.AUTHORIZATION, adminToken()))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("un id inexistente devuelve 404 y un operador recibe 403 en todo")
    void missingAndForbidden() throws Exception {
        String admin = adminToken();
        mockMvc.perform(get(USERS + "/999999").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNotFound());
        mockMvc.perform(delete(USERS + "/999999").header(HttpHeaders.AUTHORIZATION, admin)).andExpect(status().isNotFound());

        String operator = tokenOf("operador", PASSWORD);
        mockMvc.perform(get(USERS).header(HttpHeaders.AUTHORIZATION, operator)).andExpect(status().isForbidden());
        createUser(operator, "intruso", "ADMIN").andExpect(status().isForbidden());
        assertThat(users.existsByUsernameIgnoreCase("intruso")).isFalse();
    }
}
