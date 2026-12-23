package io.github.srne0.inventory.auth;

import io.github.srne0.inventory.auth.dto.LoginRequest;
import io.github.srne0.inventory.auth.dto.TokenResponse;
import io.github.srne0.inventory.common.config.SecurityConfig;
import io.github.srne0.inventory.common.config.SecurityProblemHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Sin @WithMockUser: el login tiene que ser accesible sin autenticar.
@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, SecurityProblemHandler.class})
class AuthControllerTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private AuthService service;

    @Test
    @DisplayName("el login es público y devuelve el token")
    void loginIsPublic() throws Exception {
        when(service.login(any(LoginRequest.class))).thenReturn(TokenResponse.bearer("abc.def.ghi", 3600));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Admin\",\"password\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("abc.def.ghi"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600));
    }

    @Test
    @DisplayName("las credenciales inválidas devuelven 401 como ProblemDetail sin detalles")
    void badCredentialsReturn401() throws Exception {
        when(service.login(any(LoginRequest.class))).thenThrow(new BadCredentialsException("Bad credentials"));

        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Admin\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Credenciales inválidas"));
    }

    @Test
    @DisplayName("un cuerpo sin usuario ni contraseña devuelve 400 y no llega al servicio")
    void emptyBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("username", "password")));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("la contraseña no aparece en el toString de la petición")
    void passwordIsNotInToString() {
        org.assertj.core.api.Assertions.assertThat(new LoginRequest("Admin", "secreta-123").toString())
                .contains("Admin")
                .doesNotContain("secreta-123");
    }
}
