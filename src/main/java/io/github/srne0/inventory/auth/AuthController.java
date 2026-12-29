package io.github.srne0.inventory.auth;

import io.github.srne0.inventory.auth.dto.LoginRequest;
import io.github.srne0.inventory.auth.dto.TokenResponse;
import io.github.srne0.inventory.common.openapi.ApiBadRequest;
import io.github.srne0.inventory.common.openapi.ApiUnauthorized;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(path = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Autenticación", description = "Inicio de sesión y emisión del token de acceso")
public class AuthController {

    private final AuthService service;

    public AuthController(AuthService service) {
        this.service = service;
    }

    @Operation(
            summary = "Iniciar sesión",
            description = "Valida usuario y contraseña y devuelve un JWT para enviar en la cabecera "
                    + "Authorization: Bearer <token>. Un usuario inexistente, una contraseña incorrecta y un "
                    + "usuario inactivo responden lo mismo (401), para no revelar qué usuarios existen. "
                    + "No hay revocación: el token vale hasta que caduca."
    )
    @ApiResponse(responseCode = "200", description = "Sesión iniciada; devuelve el token y su vigencia")
    @ApiBadRequest
    @ApiUnauthorized
    @SecurityRequirements   // vacío: el login no exige token (es el que lo da)
    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return service.login(request);
    }
}
