package io.github.srne0.inventory.user;

import io.github.srne0.inventory.common.config.SecurityConfig;
import io.github.srne0.inventory.common.config.SecurityProblemHandler;
import io.github.srne0.inventory.common.pagination.InvalidSortException;
import io.github.srne0.inventory.user.dto.UserCreateRequest;
import io.github.srne0.inventory.user.dto.UserResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, SecurityProblemHandler.class})
@WithMockUser(roles = "ADMIN")
class UserControllerTests {

    private static final Instant NOW = Instant.parse("2026-12-23T12:00:00Z");
    private static final String VALID_CREATE = """
            {"username":"ana.perez","password":"una-clave-larga-y-correcta","role":"OPERATOR"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private UserService service;

    private UserResponse response() {
        return new UserResponse(7L, "ana.perez", Role.OPERATOR, true, NOW, NOW);
    }

    @Test
    @DisplayName("POST válido devuelve 201 con Location y sin contraseña en la respuesta")
    void createReturns201WithoutThePassword() throws Exception {
        when(service.create(any(UserCreateRequest.class))).thenReturn(response());

        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/users/7"))
                .andExpect(jsonPath("$.username").value("ana.perez"))
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString("una-clave-larga"))));
    }

    @Test
    @DisplayName("POST inválido devuelve 400 con un error por campo, incluido el motivo de la contraseña")
    void createWithInvalidFieldsReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ab\",\"password\":\"corta\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("username", "password", "role")))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].message",
                        org.hamcrest.Matchers.hasItem(containsString("al menos 12 caracteres"))));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("un rol que no existe devuelve 400")
    void unknownRoleReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON).content("""
                        {"username":"ana.perez","password":"una-clave-larga-y-correcta","role":"SUPERADMIN"}"""))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("un nombre duplicado devuelve 409")
    void duplicateReturns409() throws Exception {
        when(service.create(any(UserCreateRequest.class))).thenThrow(new DuplicateUsernameException("ana.perez"));

        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Ya existe un usuario con el nombre \"ana.perez\""));
    }

    @Test
    @DisplayName("GET por id devuelve 200 y un id inexistente devuelve 404")
    void getReturns200Or404() throws Exception {
        when(service.get(7L)).thenReturn(response());
        when(service.get(99L)).thenThrow(new UserNotFoundException(99L));

        mockMvc.perform(get("/api/v1/users/7")).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("password"))));
        mockMvc.perform(get("/api/v1/users/99")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("el listado devuelve un PagedModel sin contraseñas")
    void listReturnsPagedModel() throws Exception {
        when(service.list(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(response()), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/v1/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("ana.perez"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(content().string(not(containsString("password"))));
    }

    @Test
    @DisplayName("ordenar por passwordHash devuelve 400 y no revela el campo como válido")
    void sortByPasswordHashReturns400() throws Exception {
        when(service.list(any(Pageable.class)))
                .thenThrow(new InvalidSortException("passwordHash", Set.of("id", "username")));

        mockMvc.perform(get("/api/v1/users").param("sort", "passwordHash"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Campos permitidos: id, username")));
    }

    @Test
    @DisplayName("DELETE devuelve 204 y el último administrador devuelve 409")
    void deleteReturns204Or409() throws Exception {
        mockMvc.perform(delete("/api/v1/users/7")).andExpect(status().isNoContent());
        verify(service).deactivate(7L);

        doThrow(new LastAdminException()).when(service).deactivate(1L);
        mockMvc.perform(delete("/api/v1/users/1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("último administrador")));
    }

    @Test
    @DisplayName("POST /reactivate devuelve 200")
    void reactivateReturns200() throws Exception {
        when(service.reactivate(7L)).thenReturn(response());

        mockMvc.perform(post("/api/v1/users/7/reactivate")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    @DisplayName("un operador no puede nada con los usuarios, ni siquiera consultar: 403 y no llega al servicio")
    void operatorIsForbiddenEverywhere() throws Exception {
        mockMvc.perform(get("/api/v1/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users/7")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(delete("/api/v1/users/7")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/users/7/reactivate")).andExpect(status().isForbidden());

        verify(service, never()).create(any(UserCreateRequest.class));
        verify(service, never()).deactivate(7L);
    }
}
