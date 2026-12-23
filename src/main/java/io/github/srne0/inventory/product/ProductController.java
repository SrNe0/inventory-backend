package io.github.srne0.inventory.product;

import io.github.srne0.inventory.common.openapi.ApiBadRequest;
import io.github.srne0.inventory.common.openapi.ApiConflict;
import io.github.srne0.inventory.common.openapi.ApiNotFound;
import io.github.srne0.inventory.common.openapi.ApiUnprocessable;
import io.github.srne0.inventory.common.security.AdminOnly;
import io.github.srne0.inventory.common.security.AnyRole;
import io.github.srne0.inventory.product.dto.ProductCreateRequest;
import io.github.srne0.inventory.product.dto.ProductFilter;
import io.github.srne0.inventory.product.dto.ProductResponse;
import io.github.srne0.inventory.product.dto.ProductUpdateRequest;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

@RestController
@RequestMapping(path = "/api/v1/products", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Productos", description = "Alta, consulta, edición, baja lógica y reactivación de productos")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @Operation(
            summary = "Crear un producto",
            description = "Registra un producto con su stock inicial. El SKU se normaliza (sin espacios y en "
                    + "mayúsculas), es único y no se puede cambiar después; un SKU de un producto dado de baja "
                    + "sigue ocupado. El precio admite como máximo 10 dígitos enteros y 2 decimales."
    )
    @ApiResponse(
            responseCode = "201",
            description = "Producto creado; incluye la cabecera Location con la URI del nuevo recurso",
            headers = @Header(
                    name = "Location",
                    description = "URI del producto recién creado",
                    schema = @Schema(type = "string", format = "uri")))
    @ApiBadRequest
    @ApiConflict
    @ApiUnprocessable
    @AdminOnly
    @PostMapping
    public ResponseEntity<ProductResponse> create(@Valid @RequestBody ProductCreateRequest request) {
        ProductResponse created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @Operation(
            summary = "Listar productos paginados",
            description = "Devuelve una página de productos en formato PagedModel (content + page). "
                    + "Tamaño por defecto: 20; máximo: 100 (un size mayor se recorta en silencio a 100, "
                    + "por lo que el cliente debe consultar siempre page.size y page.totalElements). "
                    + "Orden por defecto: name ascendente. Campos permitidos en sort: "
                    + "id, sku, name, price, createdAt, updatedAt. Los filtros son opcionales y se combinan con AND; "
                    + "sin el filtro active se devuelven también los productos dados de baja."
    )
    @ApiResponse(responseCode = "200", description = "Página de productos obtenida correctamente")
    @ApiBadRequest
    @AnyRole
    @GetMapping
    public PagedModel<ProductResponse> list(@ParameterObject ProductFilter filter,
                                            @ParameterObject @SortDefault("name") Pageable pageable) {
        return new PagedModel<>(service.list(filter, pageable));
    }

    @Operation(summary = "Obtener un producto",
            description = "Devuelve el producto con el id indicado, incluida su versión.")
    @ApiResponse(responseCode = "200", description = "Producto encontrado")
    @ApiBadRequest
    @ApiNotFound
    @AnyRole
    @GetMapping("/{id}")
    public ProductResponse get(@PathVariable Long id) {
        return service.get(id);
    }

    @Operation(
            summary = "Reemplazar un producto",
            description = "Reemplaza los datos editables (PUT). Debe enviarse la versión que el cliente leyó: si no "
                    + "coincide con la vigente, otra persona modificó el producto y responde 409. El SKU no se puede "
                    + "cambiar y el stock solo cambia mediante movimientos de inventario: si se envían sku o stock "
                    + "se ignoran."
    )
    @ApiResponse(responseCode = "200", description = "Producto actualizado; la respuesta lleva la nueva versión")
    @ApiBadRequest
    @ApiNotFound
    @ApiConflict
    @ApiUnprocessable
    @AdminOnly
    @PutMapping("/{id}")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductUpdateRequest request) {
        return service.update(id, request);
    }

    @Operation(
            summary = "Dar de baja un producto",
            description = "Baja lógica: marca el producto como inactivo y conserva su historial. Es idempotente: "
                    + "dar de baja un producto que ya está inactivo también responde 204."
    )
    @ApiResponse(responseCode = "204", description = "Producto dado de baja")
    @ApiBadRequest
    @ApiNotFound
    @AdminOnly
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        service.deactivate(id);
    }

    @Operation(summary = "Reactivar un producto",
            description = "Vuelve a marcar como activo un producto dado de baja.")
    @ApiResponse(responseCode = "200", description = "Producto reactivado")
    @ApiBadRequest
    @ApiNotFound
    @AdminOnly
    @PostMapping("/{id}/reactivate")
    public ProductResponse reactivate(@PathVariable Long id) {
        return service.reactivate(id);
    }
}
