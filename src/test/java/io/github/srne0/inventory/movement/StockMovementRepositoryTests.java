package io.github.srne0.inventory.movement;

import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.product.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.persistence.EntityManager;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// replace = NONE: sin esto, @DataJpaTest sustituiría el datasource por una H2 en memoria.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class StockMovementRepositoryTests {

    private static final String INSERT = """
            INSERT INTO stock_movement (product_id, type, quantity, previous_stock, new_stock, reason, created_by)
            VALUES (?, ?, ?, ?, ?, ?, 'diego')""";

    @Autowired
    private StockMovementRepository repository;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;

    private Long productId;

    @BeforeEach
    void insertProduct() {
        Long categoryId = jdbc.queryForObject("INSERT INTO category (name) VALUES ('movimientos') RETURNING id", Long.class);
        productId = jdbc.queryForObject("""
                INSERT INTO product (sku, name, price, stock, category_id)
                VALUES ('MOV-1', 'Producto de prueba', 10.00, 10, ?) RETURNING id""", Long.class, categoryId);
    }

    private void insert(String type, int quantity, int previous, int next, String reason) {
        jdbc.update(INSERT, productId, type, quantity, previous, next, reason);
    }

    @Test
    @DisplayName("guardar asigna id y fecha y conserva todos los campos")
    void saveRoundTrip() {
        Product product = entityManager.getReference(Product.class, productId);
        StockMovement saved = repository.saveAndFlush(
                new StockMovement(product, MovementType.EXIT, 4, 10, 6, "venta", "diego"));
        entityManager.clear();

        StockMovement found = repository.findById(saved.getId()).orElseThrow();
        assertThat(found.getId()).isNotNull();
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getType()).isEqualTo(MovementType.EXIT);
        assertThat(found.getQuantity()).isEqualTo(4);
        assertThat(found.getPreviousStock()).isEqualTo(10);
        assertThat(found.getNewStock()).isEqualTo(6);
        assertThat(found.getReason()).isEqualTo("venta");
        assertThat(found.getCreatedBy()).isEqualTo("diego");
    }

    @Test
    @DisplayName("movimientos válidos de cada tipo; la razón es opcional salvo en el ajuste")
    void validMovements() {
        assertThatCode(() -> {
            insert("ENTRY", 5, 10, 15, null);
            insert("EXIT", 3, 15, 12, "  ");
            insert("ADJUSTMENT", 7, 12, 7, "conteo físico");
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("un ajuste puede dejar el stock en 0 y puede confirmar el mismo stock")
    void adjustmentToZeroAndToTheSameStock() {
        assertThatCode(() -> {
            insert("ADJUSTMENT", 0, 10, 0, "producto agotado en el conteo");
            insert("ADJUSTMENT", 0, 0, 0, "el conteo confirma que no hay stock");
        }).doesNotThrowAnyException();
    }

    static Stream<Arguments> invalidMovements() {
        return Stream.of(
                Arguments.of("tipo desconocido", "TRANSFER", 1, 10, 11, "x"),
                Arguments.of("entrada con cantidad 0", "ENTRY", 0, 10, 10, null),
                Arguments.of("salida con cantidad 0", "EXIT", 0, 10, 10, null),
                Arguments.of("cantidad negativa en el ajuste", "ADJUSTMENT", -1, 10, -1, "x"),
                Arguments.of("entrada que no suma", "ENTRY", 5, 10, 14, null),
                Arguments.of("salida que no resta", "EXIT", 3, 10, 8, null),
                Arguments.of("salida que deja stock negativo", "EXIT", 12, 10, -2, null),
                Arguments.of("ajuste con un nuevo stock distinto del contado", "ADJUSTMENT", 5, 10, 6, "x"),
                Arguments.of("stock previo negativo", "ENTRY", 5, -1, 4, null),
                Arguments.of("ajuste sin razón", "ADJUSTMENT", 5, 10, 5, null),
                Arguments.of("ajuste con razón en blanco", "ADJUSTMENT", 5, 10, 5, "   "));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("invalidMovements")
    @DisplayName("la base de datos rechaza los movimientos que violan una regla")
    void rejectsInvalidMovements(String ignored, String type, int quantity, int previous, int next, String reason) {
        assertThatThrownBy(() -> insert(type, quantity, previous, next, reason))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("el autor es obligatorio")
    void createdByIsRequired() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO stock_movement (product_id, type, quantity, previous_stock, new_stock, created_by)
                VALUES (?, 'ENTRY', 1, 0, 1, NULL)""", productId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("no se puede registrar un movimiento de un producto inexistente")
    void productMustExist() {
        assertThatThrownBy(() -> jdbc.update(INSERT, 999_999L, "ENTRY", 1, 0, 1, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("un producto con movimientos no se puede borrar")
    void productWithMovementsCannotBeDeleted() {
        insert("ENTRY", 1, 10, 11, null);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM product WHERE id = ?", productId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("el trigger rechaza UPDATE aunque sea una columna inofensiva")
    void updateIsRejected() {
        insert("ENTRY", 1, 10, 11, null);

        assertThatThrownBy(() -> jdbc.update("UPDATE stock_movement SET reason = 'cambio' WHERE product_id = ?", productId))
                .hasMessageContaining("inmutables")
                .hasMessageContaining("UPDATE");
    }

    @Test
    @DisplayName("el trigger rechaza DELETE")
    void deleteIsRejected() {
        insert("ENTRY", 1, 10, 11, null);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM stock_movement WHERE product_id = ?", productId))
                .hasMessageContaining("inmutables")
                .hasMessageContaining("DELETE");
    }

    @Test
    @DisplayName("limitación documentada: TRUNCATE no dispara el trigger de fila (lo usan las pruebas para limpiar)")
    void truncateIsNotBlocked() {
        insert("ENTRY", 1, 10, 11, null);

        jdbc.execute("TRUNCATE TABLE stock_movement");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_movement", Long.class)).isZero();
    }

    @Test
    @DisplayName("el índice del historial ordena por producto y fecha descendente")
    void historyIndexExists() {
        String definition = jdbc.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = 'ix_stock_movement_product_created'", String.class);

        assertThat(definition).contains("product_id, created_at DESC");
    }
}
