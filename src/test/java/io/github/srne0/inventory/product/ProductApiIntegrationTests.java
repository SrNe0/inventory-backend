package io.github.srne0.inventory.product;

import com.jayway.jsonpath.JsonPath;
import io.github.srne0.inventory.AuthenticatedMockMvcConfiguration;
import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración de punta a punta de productos: HTTP, validación, servicio, JPA y PostgreSQL real.
 * Sin @Transactional: cada petición confirma su propia transacción.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthenticatedMockMvcConfiguration.class})
class ProductApiIntegrationTests {

    private static final String BASE = "/api/v1/products";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Category category;

    @BeforeEach
    void setUp() {
        productRepository.deleteAll();
        categoryRepository.deleteAll();
        category = categoryRepository.save(new Category("Bebidas", null));
    }

    private String createJson(String sku, String name, String price, long categoryId) {
        return """
                {"sku":"%s","name":"%s","price":%s,"stock":10,"minStock":2,"categoryId":%d}"""
                .formatted(sku, name, price, categoryId);
    }

    private String updateJson(String name, long categoryId, long version) {
        return """
                {"name":"%s","price":12.50,"minStock":3,"categoryId":%d,"version":%d}"""
                .formatted(name, categoryId, version);
    }

    private ResultActions create(String json) throws Exception {
        return mockMvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private long createAndGetId(String sku, String name) throws Exception {
        MvcResult result = create(createJson(sku, name, "10.00", category.getId()))
                .andExpect(status().isCreated()).andReturn();
        Number id = JsonPath.read(result.getResponse().getContentAsString(StandardCharsets.UTF_8), "$.id");
        return id.longValue();
    }

    @Test
    @DisplayName("ciclo completo: crear, actualizar con versión, baja lógica idempotente y reactivación")
    void fullLifecycle() throws Exception {
        MvcResult created = create(createJson("  ab-1 ", "Agua", "10.50", category.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sku").value("AB-1"))
                .andExpect(jsonPath("$.price").value(10.50))
                .andExpect(jsonPath("$.stock").value(10))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.categoryName").value("Bebidas"))
                .andReturn();
        String location = created.getResponse().getHeader("Location");

        mockMvc.perform(put(location).contentType(MediaType.APPLICATION_JSON).content(updateJson("Agua 1 L", category.getId(), 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Agua 1 L"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.stock").value(10))
                .andExpect(jsonPath("$.sku").value("AB-1"));

        mockMvc.perform(delete(location)).andExpect(status().isNoContent());
        mockMvc.perform(get(location)).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(delete(location)).andExpect(status().isNoContent());
        assertThat(productRepository.count()).isEqualTo(1);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post(location + "/reactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    @DisplayName("un PUT con una versión desfasada devuelve 409 y no cambia nada")
    void staleVersionIsRejected() throws Exception {
        long id = createAndGetId("AB-1", "Agua");

        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson("Cambio de B", category.getId(), 0)))
                .andExpect(status().isOk());

        // El usuario A abrió el formulario cuando la versión era 0 y guarda ahora.
        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson("Cambio de A", category.getId(), 0)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(StaleProductVersionException.MESSAGE));

        mockMvc.perform(get(BASE + "/" + id)).andExpect(jsonPath("$.name").value("Cambio de B"));
    }

    @Test
    @DisplayName("un PUT no cambia el stock aunque se envíe")
    void stockIsIgnoredOnUpdate() throws Exception {
        long id = createAndGetId("AB-1", "Agua");

        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON).content("""
                        {"stock":999,"sku":"OTRO","name":"Agua","price":1,"minStock":0,"categoryId":%d,"version":0}"""
                        .formatted(category.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(10))
                .andExpect(jsonPath("$.sku").value("AB-1"));
    }

    @Test
    @DisplayName("el SKU es único sin distinguir mayúsculas y un SKU inactivo sigue ocupado")
    void skuUniqueness() throws Exception {
        long id = createAndGetId("AB-1", "Agua");

        create(createJson("ab-1", "Otra", "1.00", category.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", not(containsString("dado de baja"))));

        mockMvc.perform(delete(BASE + "/" + id)).andExpect(status().isNoContent());

        create(createJson("AB-1", "Otra", "1.00", category.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("dado de baja")))
                .andExpect(jsonPath("$.detail", containsString("/api/v1/products/" + id + "/reactivate")));

        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("una categoría inexistente devuelve 422 al crear y al actualizar")
    void unknownCategoryReturns422() throws Exception {
        create(createJson("AB-1", "Agua", "1.00", 999_999))
                .andExpect(status().isUnprocessableContent());

        long id = createAndGetId("AB-2", "Agua");
        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson("Agua", 999_999, 0)))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    @DisplayName("el precio con más de 2 decimales o demasiado grande devuelve 400, no se redondea")
    void priceIsValidated() throws Exception {
        create(createJson("AB-1", "Agua", "10.555", category.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("price"));
        create(createJson("AB-2", "Agua", "99999999999.99", category.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("price"));

        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("un id inexistente devuelve 404 en GET, PUT, DELETE y reactivate")
    void missingProductReturns404() throws Exception {
        mockMvc.perform(get(BASE + "/999999")).andExpect(status().isNotFound());
        mockMvc.perform(put(BASE + "/999999").contentType(MediaType.APPLICATION_JSON)
                .content(updateJson("X", category.getId(), 0))).andExpect(status().isNotFound());
        mockMvc.perform(delete(BASE + "/999999")).andExpect(status().isNotFound());
        mockMvc.perform(post(BASE + "/999999/reactivate")).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("el listado pagina, ordena por precio y rechaza campos no permitidos")
    void listPaginatesAndSorts() throws Exception {
        for (int i = 1; i <= 5; i++) {
            create(createJson("SKU-" + i, "Producto " + i, i + ".00", category.getId()))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(get(BASE).param("size", "2").param("page", "1").param("sort", "price,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].sku").value("SKU-3"))
                .andExpect(jsonPath("$.content[1].sku").value("SKU-2"))
                .andExpect(jsonPath("$.page.totalElements").value(5))
                .andExpect(jsonPath("$.page.totalPages").value(3));

        mockMvc.perform(get(BASE).param("sort", "stock")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("los filtros del listado se combinan y respetan la paginación")
    void listFilters() throws Exception {
        Category other = categoryRepository.save(new Category("Snacks", null));
        long water = createAndGetId("AB-1", "Agua");
        createAndGetId("AB-2", "Jugo");
        create(createJson("SN-1", "Papas", "1.00", other.getId())).andExpect(status().isCreated());
        mockMvc.perform(delete(BASE + "/" + water)).andExpect(status().isNoContent());

        mockMvc.perform(get(BASE).param("categoryId", String.valueOf(category.getId())).param("active", "true"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("AB-2"));
        mockMvc.perform(get(BASE).param("active", "false"))
                .andExpect(jsonPath("$.content[0].sku").value("AB-1"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        // createJson usa stock 10 y mínimo 2: ninguno está en stock bajo.
        mockMvc.perform(get(BASE).param("lowStock", "true"))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get(BASE).param("size", "1"))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    @DisplayName("el filtro por nombre ignora mayúsculas y trata % como literal")
    void filterByName() throws Exception {
        create(createJson("AB-1", "Jugo 100% natural", "1.00", category.getId())).andExpect(status().isCreated());
        create(createJson("AB-2", "Caja 100 unidades", "1.00", category.getId())).andExpect(status().isCreated());

        mockMvc.perform(get(BASE).param("name", "JUGO"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("AB-1"));
        mockMvc.perform(get(BASE).param("name", "100%"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].sku").value("AB-1"));
    }

    @Test
    @DisplayName("un PUT puede mover el producto a otra categoría y reactivar un activo no cambia la versión")
    void moveCategoryAndReactivateActive() throws Exception {
        long id = createAndGetId("AB-1", "Agua");
        Category other = categoryRepository.save(new Category("Snacks", null));

        mockMvc.perform(put(BASE + "/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson("Agua", other.getId(), 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categoryName").value("Snacks"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(post(BASE + "/" + id + "/reactivate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    @DisplayName("listar productos de varias categorías no hace una consulta por categoría (sin N+1)")
    void listDoesNotCauseNPlusOne() throws Exception {
        for (int c = 1; c <= 4; c++) {
            Category other = categoryRepository.save(new Category("Categoría " + c, null));
            for (int p = 1; p <= 2; p++) {
                create(createJson("C" + c + "-P" + p, "Producto " + c + p, "1.00", other.getId()))
                        .andExpect(status().isCreated());
            }
        }

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        mockMvc.perform(get(BASE).param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(8))
                .andExpect(jsonPath("$.content[0].categoryName").exists());

        // Una consulta con JOIN (y a lo sumo el conteo del total). Sin el grafo de entidad
        // serían 1 + una por cada categoría distinta.
        assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(2);
    }

    @Test
    @DisplayName("el producto conserva el precio exacto en la base")
    void priceIsStoredExactly() throws Exception {
        long id = createAndGetId("AB-1", "Agua");

        Product stored = productRepository.findById(id).orElseThrow();
        assertThat(stored.getPrice()).isEqualByComparingTo(new BigDecimal("10.00"));
        assertThat(List.of(stored.getSku())).containsExactly("AB-1");
    }
}
