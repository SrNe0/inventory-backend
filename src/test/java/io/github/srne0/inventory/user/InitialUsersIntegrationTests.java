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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Usuarios iniciales de punta a punta: definidos por variables, creados al arrancar con PostgreSQL
 * real y usables para entrar a la API con cada rol.
 */
@SpringBootTest(properties = {
        "inventory.initial-users.admin-username=semilla-admin",
        "inventory.initial-users.admin-password=clave-semilla-admin-1",
        "inventory.initial-users.operator-username=semilla-operador",
        "inventory.initial-users.operator-password=clave-semilla-operador-1"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InitialUsersIntegrationTests {

    private static final String ADMIN_PASSWORD = "clave-semilla-admin-1";
    private static final String OPERATOR_PASSWORD = "clave-semilla-operador-1";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private InitialUsersRunner runner;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void seed() {
        // El contexto ya los creó al arrancar; tras la limpieza de otra prueba se recrean (idempotente).
        runner.run(null);
    }

    @AfterEach
    void cleanUp() {
        userRepository.findByUsernameIgnoreCase("semilla-admin").ifPresent(userRepository::delete);
        userRepository.findByUsernameIgnoreCase("semilla-operador").ifPresent(userRepository::delete);
    }

    private String login(String username, String password) throws Exception {
        String body = """
                {"username":"%s","password":"%s"}""".formatted(username, password);
        ResultActions result = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.accessToken");
    }

    private ResultActions getWith(String token, String url) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    @Test
    @DisplayName("se crean con su rol, activos y con la contraseña guardada como hash BCrypt")
    void usersAreCreatedWithTheirRole() {
        User admin = userRepository.findByUsernameIgnoreCase("semilla-admin").orElseThrow();
        User operator = userRepository.findByUsernameIgnoreCase("semilla-operador").orElseThrow();

        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(operator.getRole()).isEqualTo(Role.OPERATOR);
        assertThat(admin.isActive()).isTrue();
        assertThat(admin.getPasswordHash()).startsWith("$2").isNotEqualTo(ADMIN_PASSWORD);
        assertThat(passwordEncoder.matches(ADMIN_PASSWORD, admin.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("reiniciar no duplica usuarios")
    void restartDoesNotDuplicate() {
        long before = userRepository.count();

        runner.run(null);
        runner.run(null);

        assertThat(userRepository.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("reiniciar NO pisa una contraseña que el usuario ya cambió")
    void restartKeepsAChangedPassword() throws Exception {
        User admin = userRepository.findByUsernameIgnoreCase("semilla-admin").orElseThrow();
        admin.setPasswordHash(passwordEncoder.encode("clave-nueva-del-usuario-1"));
        userRepository.saveAndFlush(admin);

        runner.run(null);

        assertThat(login("semilla-admin", "clave-nueva-del-usuario-1")).isNotBlank();
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"semilla-admin","password":"%s"}""".formatted(ADMIN_PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("reiniciar NO reactiva ni cambia el rol de un usuario existente")
    void restartKeepsStateAndRole() {
        User operator = userRepository.findByUsernameIgnoreCase("semilla-operador").orElseThrow();
        operator.setActive(false);
        operator.setRole(Role.ADMIN);
        userRepository.saveAndFlush(operator);

        runner.run(null);

        User after = userRepository.findByUsernameIgnoreCase("semilla-operador").orElseThrow();
        assertThat(after.isActive()).isFalse();
        assertThat(after.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    @DisplayName("el administrador inicial entra y puede gestionar usuarios")
    void adminCanLoginAndManageUsers() throws Exception {
        getWith(login("semilla-admin", ADMIN_PASSWORD), "/api/v1/users").andExpect(status().isOk());
    }

    @Test
    @DisplayName("el operador inicial entra, lee el catálogo y recibe 403 en la gestión de usuarios")
    void operatorCanLoginButNotManageUsers() throws Exception {
        String token = login("semilla-operador", OPERATOR_PASSWORD);

        getWith(token, "/api/v1/categories").andExpect(status().isOk());
        getWith(token, "/api/v1/users").andExpect(status().isForbidden());
    }
}
