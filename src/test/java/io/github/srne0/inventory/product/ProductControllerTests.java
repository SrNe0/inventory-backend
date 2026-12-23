package io.github.srne0.inventory.product;

import io.github.srne0.inventory.common.pagination.InvalidSortException;
import io.github.srne0.inventory.product.dto.ProductCreateRequest;
import io.github.srne0.inventory.product.dto.ProductFilter;
import io.github.srne0.inventory.product.dto.ProductResponse;
import io.github.srne0.inventory.product.dto.ProductUpdateRequest;
import io.github.srne0.inventory.common.config.SecurityConfig;
import io.github.srne0.inventory.common.config.SecurityProblemHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductController.class)
// La seguridad real (SecurityConfig) protege las rutas; el JwtDecoder se simula porque aquí no se validan tokens.
@Import({SecurityConfig.class, SecurityProblemHandler.class})
@WithMockUser(roles = "ADMIN")
class ProductControllerTests {

    private static final Instant NOW = Instant.parse("2026-11-29T12:00:00Z");
    private static final String VALID_CREATE = """
            {"sku":"AB-1","name":"Agua","price":10.50,"stock":20,"minStock":5,"categoryId":1}""";
    private static final String VALID_UPDATE = """
            {"name":"Agua 1 L","price":12.50,"minStock":3,"categoryId":1,"version":0}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private ProductService service;

    private ProductResponse response(long version) {
        return new ProductResponse(7L, "AB-1", "Agua", null, new BigDecimal("10.50"), 20, 5, null,
                1L, "Bebidas", true, version, NOW, NOW);
    }

    @Test
    @DisplayName("POST válido devuelve 201 con Location y el cuerpo creado")
    void createReturns201() throws Exception {
        when(service.create(any(ProductCreateRequest.class))).thenReturn(response(0));

        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/v1/products/7"))
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.categoryName").value("Bebidas"))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    @DisplayName("POST con precio de 3 decimales y sin stock devuelve 400 con un error por campo")
    void createWithInvalidFieldsReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content("""
                        {"sku":"AB-1","name":"Agua","price":10.555,"minStock":5,"categoryId":1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("price", "stock")));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("POST con un SKU con espacios internos o precio negativo devuelve 400")
    void createWithBadSkuAndNegativePriceReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content("""
                        {"sku":"AB 1","name":"Agua","price":-1,"stock":1,"minStock":0,"categoryId":1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field", containsInAnyOrder("sku", "price")));
    }

    @Test
    @DisplayName("POST con una URL de imagen sin http(s) devuelve 400")
    void createWithBadImageUrlReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content("""
                        {"sku":"AB-1","name":"Agua","price":1,"stock":1,"minStock":0,"imageUrl":"ftp://x","categoryId":1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("imageUrl"));
    }

    @Test
    @DisplayName("PUT sin version devuelve 400: es obligatoria")
    void updateWithoutVersionReturns400() throws Exception {
        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content("""
                        {"name":"Agua 1 L","price":12.50,"minStock":3,"categoryId":1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("version"));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("PUT válido devuelve 200 con la nueva versión")
    void updateReturns200() throws Exception {
        when(service.update(eq(7L), any(ProductUpdateRequest.class))).thenReturn(response(1));

        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    @DisplayName("PUT ignora los campos sku y stock si se envían")
    void updateIgnoresSkuAndStock() throws Exception {
        when(service.update(eq(7L), any(ProductUpdateRequest.class))).thenReturn(response(1));

        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content("""
                        {"sku":"OTRO","stock":999,"name":"Agua","price":1,"minStock":0,"categoryId":1,"version":0}"""))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET por id devuelve 200 y GET de un id que no es número devuelve 400")
    void getReturns200() throws Exception {
        when(service.get(7L)).thenReturn(response(0));

        mockMvc.perform(get("/api/v1/products/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("AB-1"));
        mockMvc.perform(get("/api/v1/products/abc")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("el listado devuelve un PagedModel con tamaño 20 y orden por name")
    void listReturnsPagedModel() throws Exception {
        when(service.list(any(ProductFilter.class), any(Pageable.class))).thenReturn(
                new PageImpl<>(List.of(response(0)), PageRequest.of(0, 20), 41));

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sku").value("AB-1"))
                .andExpect(jsonPath("$.page.totalElements").value(41))
                .andExpect(jsonPath("$.page.size").value(20));

        org.mockito.ArgumentCaptor<Pageable> captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
        verify(service).list(eq(ProductFilter.none()), captor.capture());
        org.assertj.core.api.Assertions.assertThat(captor.getValue().getPageSize()).isEqualTo(20);
        org.assertj.core.api.Assertions.assertThat(captor.getValue().getSort().getOrderFor("name")).isNotNull();
    }

    @Test
    @DisplayName("los parámetros de consulta se enlazan al filtro")
    void listBindsFilters() throws Exception {
        when(service.list(any(ProductFilter.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/v1/products")
                        .param("name", "agua")
                        .param("categoryId", "3")
                        .param("active", "false")
                        .param("lowStock", "true"))
                .andExpect(status().isOk());

        verify(service).list(eq(new ProductFilter("agua", 3L, false, true)), any(Pageable.class));
    }

    @Test
    @DisplayName("un filtro mal tipado devuelve 400 sin exponer mensajes internos")
    void badFilterTypeReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("categoryId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.errors[0].field").value("categoryId"))
                .andExpect(jsonPath("$.errors[0].message").value("El valor no es válido"));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("DELETE devuelve 204 y POST /reactivate devuelve 200")
    void deleteAndReactivate() throws Exception {
        when(service.reactivate(7L)).thenReturn(response(2));

        mockMvc.perform(delete("/api/v1/products/7")).andExpect(status().isNoContent());
        verify(service).deactivate(7L);

        mockMvc.perform(post("/api/v1/products/7/reactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2));
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    @DisplayName("un operador puede leer pero no escribir ni reactivar: da 403 y no llega al servicio")
    void operatorCanReadButNotWrite() throws Exception {
        when(service.get(7L)).thenReturn(response(0));

        mockMvc.perform(get("/api/v1/products/7")).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/products/7")).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/products/7/reactivate")).andExpect(status().isForbidden());

        org.mockito.Mockito.verify(service, org.mockito.Mockito.never()).create(any(ProductCreateRequest.class));
        org.mockito.Mockito.verify(service, org.mockito.Mockito.never()).deactivate(7L);
        org.mockito.Mockito.verify(service, org.mockito.Mockito.never()).reactivate(7L);
    }

    @Test
    @DisplayName("un producto inexistente devuelve 404 como ProblemDetail")
    void notFoundReturns404() throws Exception {
        when(service.get(99L)).thenThrow(new ProductNotFoundException(99L));

        mockMvc.perform(get("/api/v1/products/99"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("No existe un producto con id 99"));
    }

    @Test
    @DisplayName("un SKU duplicado devuelve 409 y, si está inactivo, explica cómo reactivarlo")
    void duplicateSkuReturns409() throws Exception {
        when(service.create(any(ProductCreateRequest.class)))
                .thenThrow(new DuplicateSkuException("AB-1", 5L, true));

        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("/api/v1/products/5/reactivate")));
    }

    @Test
    @DisplayName("una versión desfasada devuelve 409")
    void staleVersionReturns409() throws Exception {
        when(service.update(eq(7L), any(ProductUpdateRequest.class))).thenThrow(new StaleProductVersionException());

        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(StaleProductVersionException.MESSAGE));
    }

    @Test
    @DisplayName("el fallo de bloqueo optimista de Hibernate también devuelve 409")
    void optimisticLockingFailureReturns409() throws Exception {
        when(service.update(eq(7L), any(ProductUpdateRequest.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Product.class, 7L));

        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(StaleProductVersionException.MESSAGE));
    }

    @Test
    @DisplayName("un fallo de concurrencia que no es de versión devuelve 409 genérico sin filtrar la causa")
    void concurrencyFailureReturns409WithoutLeaking() throws Exception {
        when(service.update(eq(7L), any(ProductUpdateRequest.class)))
                .thenThrow(new CannotAcquireLockException("deadlock detected: process 41 waits for ShareLock"));

        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail", containsString("Conflicto de concurrencia")))
                .andExpect(content().string(not(containsString("deadlock"))));
    }

    @Test
    @DisplayName("el bloqueo optimista conserva su mensaje específico aunque sea un fallo de concurrencia")
    void optimisticLockKeepsItsOwnMessage() throws Exception {
        when(service.update(eq(7L), any(ProductUpdateRequest.class)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Product.class, 7L));

        mockMvc.perform(put("/api/v1/products/7").contentType(MediaType.APPLICATION_JSON).content(VALID_UPDATE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", not(containsString("Conflicto de concurrencia"))))
                .andExpect(jsonPath("$.detail").value(StaleProductVersionException.MESSAGE));
    }

    @Test
    @DisplayName("una categoría inexistente en el cuerpo devuelve 422, no 404")
    void unknownCategoryReturns422() throws Exception {
        when(service.create(any(ProductCreateRequest.class))).thenThrow(new ReferencedCategoryNotFoundException(99L));

        mockMvc.perform(post("/api/v1/products").contentType(MediaType.APPLICATION_JSON).content(VALID_CREATE))
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("La categoría con id 99 no existe"));
    }

    @Test
    @DisplayName("un orden no permitido devuelve 400")
    void invalidSortReturns400() throws Exception {
        when(service.list(any(ProductFilter.class), any(Pageable.class))).thenThrow(new InvalidSortException("stock", Set.of("id", "name")));

        mockMvc.perform(get("/api/v1/products").param("sort", "stock"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("No se puede ordenar por \"stock\"")));
    }
}
