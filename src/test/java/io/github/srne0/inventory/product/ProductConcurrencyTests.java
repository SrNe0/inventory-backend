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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.nio.charset.StandardCharsets;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Varias personas guardan a la vez el MISMO producto partiendo de la MISMA versión.
 * Sin @Transactional: cada petición necesita su propia transacción real.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthenticatedMockMvcConfiguration.class})
class ProductConcurrencyTests {

    private static final int THREADS = 8;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    // Los productos primero: otras clases de prueba comparten la base y borran categorías.
    @AfterEach
    void cleanUp() {
        productRepository.deleteAll();
        categoryRepository.deleteAll();
    }

    @Test
    @DisplayName("PUT simultáneos con la misma versión: un 200, el resto 409 y la versión sube una sola vez")
    void concurrentUpdatesWithTheSameVersion() throws Exception {
        record Attempt(int status, String name) {
        }

        Category category = categoryRepository.saveAndFlush(new Category("Bebidas", null));
        Product product = productRepository.saveAndFlush(newProduct(category));
        long categoryId = category.getId();
        long productId = product.getId();

        CountDownLatch ready = new CountDownLatch(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Attempt> attempts = new ArrayList<>(THREADS);

        try (ExecutorService executor = Executors.newFixedThreadPool(THREADS)) {
            List<Future<Attempt>> futures = new ArrayList<>(THREADS);
            for (int i = 0; i < THREADS; i++) {
                String candidateName = "Producto-" + i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Tiempo agotado esperando la señal de salida");
                    }
                    int status = updateProduct(productId, categoryId, candidateName, 0L);
                    return new Attempt(status, candidateName);
                }));
            }

            assertThat(ready.await(10, TimeUnit.SECONDS)).as("todos los hilos listos").isTrue();
            start.countDown();

            for (Future<Attempt> future : futures) {
                attempts.add(future.get(30, TimeUnit.SECONDS));
            }
        }

        List<Integer> statuses = attempts.stream().map(Attempt::status).toList();
        assertThat(statuses)
                .hasSize(THREADS)
                .doesNotContain(500)
                .containsOnly(200, 409);

        List<Attempt> winners = attempts.stream().filter(a -> a.status() == 200).toList();
        assertThat(winners).hasSize(1);
        assertThat(attempts.stream().filter(a -> a.status() == 409).count()).isEqualTo(THREADS - 1);

        Product updated = productRepository.findById(productId).orElseThrow();
        assertThat(updated.getVersion()).isEqualTo(1L);
        assertThat(updated.getName()).isEqualTo(winners.getFirst().name());
    }

    @Test
    @DisplayName("si otra transacción confirma entre la comprobación y el UPDATE, @Version responde 409")
    void versionColumnIsTheSafetyNet() throws Exception {
        Category category = categoryRepository.saveAndFlush(new Category("Bebidas", null));
        Product product = productRepository.saveAndFlush(newProduct(category));
        long categoryId = category.getId();
        long productId = product.getId();

        // El orden importa: al salir, la conexión rival se cierra (y suelta su bloqueo)
        // antes de que el executor espere a la petición.
        try (ExecutorService executor = Executors.newSingleThreadExecutor();
             Connection rival = dataSource.getConnection()) {
            rival.setAutoCommit(false);
            try (PreparedStatement update = rival.prepareStatement(
                    "UPDATE product SET name = 'Rival', version = version + 1 WHERE id = ?")) {
                update.setLong(1, productId);
                update.executeUpdate();
            }

            // La petición todavía lee version = 0 (la rival no ha confirmado), así que pasa la
            // comparación del servicio y se queda bloqueada en su propio UPDATE.
            Future<Integer> request = executor.submit(() -> updateProduct(productId, categoryId, "Tarde", 0L));
            waitUntilAnUpdateIsBlocked();
            rival.commit();

            assertThat(request.get(30, TimeUnit.SECONDS)).isEqualTo(409);
        }

        Product stored = productRepository.findById(productId).orElseThrow();
        assertThat(stored.getName()).isEqualTo("Rival");
        assertThat(stored.getVersion()).isEqualTo(1L);
    }

    @Test
    @DisplayName("un deadlock real de PostgreSQL responde 409 con el mensaje genérico y no 500")
    void deadlockReturns409() throws Exception {
        Category original = categoryRepository.saveAndFlush(new Category("Origen", null));
        Category target = categoryRepository.saveAndFlush(new Category("Destino", null));
        long productId = productRepository.saveAndFlush(newProduct(original)).getId();
        long targetId = target.getId();

        try (ExecutorService executor = Executors.newSingleThreadExecutor();
             Connection rival = dataSource.getConnection()) {
            rival.setAutoCommit(false);

            // 1) La rival bloquea la categoría destino.
            try (Statement statement = rival.createStatement()) {
                statement.execute("SELECT id FROM category WHERE id = " + targetId + " FOR UPDATE");
            }

            // 2) El PUT mueve el producto a esa categoría: bloquea la fila del producto y se queda
            //    esperando a la categoría (la clave foránea toma un bloqueo sobre ella).
            Future<MockHttpServletResponse> request =
                    executor.submit(() -> updateProductResponse(productId, targetId, "Movido", 0L));
            waitUntilAnUpdateIsBlocked();

            // 3) La rival pide ahora la fila del producto y cierra el ciclo. PostgreSQL elige
            //    víctima al vencer deadlock_timeout (1 s) en la que lleva más tiempo esperando:
            //    el PUT. La rival queda esperando hasta que él aborta.
            try (Statement statement = rival.createStatement()) {
                statement.executeUpdate("UPDATE product SET name = 'Rival' WHERE id = " + productId);
            }
            rival.rollback();

            MockHttpServletResponse response = request.get(30, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isEqualTo(409);
            String body = response.getContentAsString(StandardCharsets.UTF_8);
            assertThat(body)
                    .contains("Conflicto de concurrencia")
                    .doesNotContain("deadlock")
                    .doesNotContain(StaleProductVersionException.MESSAGE);
        }

        // La transacción abortada no dejó nada a medias.
        Product stored = productRepository.findById(productId).orElseThrow();
        assertThat(stored.getName()).isEqualTo("Original");
        assertThat(stored.getVersion()).isZero();
    }

    private void waitUntilAnUpdateIsBlocked() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Integer blocked = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND query ILIKE 'update product%'",
                    Integer.class);
            if (blocked != null && blocked > 0) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("La petición no llegó a bloquearse en el UPDATE");
    }

    private int updateProduct(long productId, long categoryId, String name, long version) throws Exception {
        return updateProductResponse(productId, categoryId, name, version).getStatus();
    }

    private MockHttpServletResponse updateProductResponse(long productId, long categoryId, String name,
                                                          long version) throws Exception {
        String body = """
                {"name":"%s","price":2.00,"minStock":0,"categoryId":%d,"version":%d}"""
                .formatted(name, categoryId, version);
        return mockMvc.perform(put("/api/v1/products/" + productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn().getResponse();
    }

    private Product newProduct(Category category) {
        return new Product("CONC-1", "Original", null, BigDecimal.ONE, 1, 0, null, category);
    }
}
