package io.github.srne0.inventory.user;

import io.github.srne0.inventory.common.openapi.ApiBadRequest;
import io.github.srne0.inventory.common.openapi.ApiConflict;
import io.github.srne0.inventory.common.openapi.ApiNotFound;
import io.github.srne0.inventory.common.security.AdminOnly;
import io.github.srne0.inventory.user.dto.UserCreateRequest;
import io.github.srne0.inventory.user.dto.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.SortDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping(path = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Usuarios", description = "Gestión de usuarios: solo para administradores. No hay registro público")
public class UserController {

    private final UserService service;

    public UserController(UserService service) {
        this.service = service;
    }

    @Operation(
            summary = "Crear un usuario",
            description = "Da de alta un usuario con su rol. El nombre es único sin distinguir mayúsculas. La contraseña "
                    + "debe tener al menos 12 caracteres y como máximo 72 bytes en UTF-8; se guarda cifrada y nunca "
                    + "se devuelve."
    )
    @ApiResponse(
            responseCode = "201",
            description = "Usuario creado; incluye la cabecera Location con la URI del nuevo recurso",
            headers = @Header(
                    name = "Location",
                    description = "URI del usuario recién creado",
                    schema = @Schema(type = "string", format = "uri")))
    @ApiBadRequest
    @ApiConflict
    @AdminOnly
    @PostMapping
    public ResponseEntity<UserResponse> create(@Valid @RequestBody UserCreateRequest request) {
        UserResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(
            summary = "Listar usuarios paginados",
            description = "Devuelve una página de usuarios en formato PagedModel (content + page). Tamaño por "
                    + "defecto: 20; máximo: 100 (un size mayor se recorta en silencio). Orden por defecto: username "
                    + "ascendente. Campos permitidos en sort: id, username, role, createdAt, updatedAt."
    )
    @ApiResponse(responseCode = "200", description = "Página de usuarios obtenida correctamente")
    @ApiBadRequest
    @AdminOnly
    @GetMapping
    public PagedModel<UserResponse> list(@ParameterObject @SortDefault("username") Pageable pageable) {
        return new PagedModel<>(service.list(pageable));
    }

    @Operation(summary = "Obtener un usuario", description = "Devuelve los datos públicos del usuario con el id indicado.")
    @ApiResponse(responseCode = "200", description = "Usuario encontrado")
    @ApiBadRequest
    @ApiNotFound
    @AdminOnly
    @GetMapping("/{id}")
    public UserResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @Operation(
            summary = "Dar de baja a un usuario",
            description = "Baja lógica e idempotente: el usuario deja de poder iniciar sesión. No se puede dar de baja al "
                    + "último administrador activo (409), ni siquiera uno mismo. Los tokens ya emitidos siguen "
                    + "valiendo hasta que caducan."
    )
    @ApiResponse(responseCode = "204", description = "Usuario dado de baja")
    @ApiBadRequest
    @ApiNotFound
    @ApiConflict
    @AdminOnly
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.deactivate(id);
    }

    @Operation(summary = "Reactivar a un usuario", description = "Vuelve a permitir el inicio de sesión de un usuario dado de baja.")
    @ApiResponse(responseCode = "200", description = "Usuario reactivado")
    @ApiBadRequest
    @ApiNotFound
    @AdminOnly
    @PostMapping("/{id}/reactivate")
    public UserResponse reactivate(@PathVariable Long id) {
        return service.reactivate(id);
    }
}
