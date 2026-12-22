package io.github.srne0.inventory.product;

import io.github.srne0.inventory.AuthenticatedMockMvcConfiguration;
import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Regla "no se borra una categoría con productos", con PostgreSQL real y sin @Transactional. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthenticatedMockMvcConfiguration.class})
class CategoryDeletionIntegrationTests {

    private static final int RACE_ROUNDS = 25;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    // Los productos primero: otras clases de prueba comparten la base y borran categorías.
    @AfterEach
    void cleanUp() {
        productRepository.deleteAll();
        categoryRepository.deleteAll();
    }

    private Product saveProduct(String sku, Category category, boolean active) {
        Product product = new Product(sku, "Producto " + sku, null, BigDecimal.ONE, 1, 0, null, category);
        product.setActive(active);
        return productRepository.save(product);
    }

    @Test
    @DisplayName("una categoría con productos, aunque estén dados de baja, no se puede borrar")
    void categoryWithProductsCannotBeDeleted() throws Exception {
        Category category = categoryRepository.save(new Category("Bebidas", null));
        saveProduct("A", category, true);
        saveProduct("B", category, false);

        mockMvc.perform(delete("/api/v1/categories/" + category.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("2 productos asociados")));

        assertThat(categoryRepository.existsById(category.getId())).isTrue();
    }

    @Test
    @DisplayName("al quedarse sin productos la categoría se puede borrar")
    void emptyCategoryCanBeDeleted() throws Exception {
        Category category = categoryRepository.save(new Category("Bebidas", null));
        Category other = categoryRepository.save(new Category("Snacks", null));
        Product product = saveProduct("A", category, true);
        product.setCategory(other);
        productRepository.save(product);

        mockMvc.perform(delete("/api/v1/categories/" + category.getId())).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("borrar una categoría mientras se crea un producto en ella nunca deja huérfanos ni da 500")
    void deleteAndCreateRace() throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < RACE_ROUNDS; round++) {
                long categoryId = categoryRepository.save(new Category("Carrera " + round, null)).getId();
                String body = """
                        {"sku":"RACE-%d","name":"P","price":1,"stock":1,"minStock":0,"categoryId":%d}"""
                        .formatted(round, categoryId);
                CountDownLatch start = new CountDownLatch(1);

                Future<Integer> deletion = executor.submit(() -> {
                    start.await();
                    return mockMvc.perform(delete("/api/v1/categories/" + categoryId))
                            .andReturn().getResponse().getStatus();
                });
                Future<Integer> creation = executor.submit(() -> {
                    start.await();
                    return mockMvc.perform(post("/api/v1/products")
                                    .contentType(MediaType.APPLICATION_JSON).content(body))
                            .andReturn().getResponse().getStatus();
                });
                start.countDown();

                int deleted = deletion.get(30, TimeUnit.SECONDS);
                int created = creation.get(30, TimeUnit.SECONDS);
                String outcome = "ronda " + round + ": DELETE=" + deleted + ", POST=" + created;

                if (created == 201) {
                    // Ganó el alta: la categoría sigue y el borrado se rechazó.
                    assertThat(deleted).as(outcome).isEqualTo(409);
                    assertThat(categoryRepository.existsById(categoryId)).as(outcome).isTrue();
                } else {
                    // Ganó el borrado: el alta no encuentra la categoría (422) o la rechaza la FK (409).
                    assertThat(deleted).as(outcome).isEqualTo(204);
                    assertThat(created).as(outcome).isIn(422, 409);
                    assertThat(categoryRepository.existsById(categoryId)).as(outcome).isFalse();
                    assertThat(productRepository.countByCategoryId(categoryId)).as(outcome).isZero();
                }
            }
        }
    }
}
