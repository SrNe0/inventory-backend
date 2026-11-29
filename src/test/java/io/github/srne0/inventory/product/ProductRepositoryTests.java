package io.github.srne0.inventory.product;

import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// replace = NONE: sin esto, @DataJpaTest sustituiría el datasource por una H2 en memoria.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class ProductRepositoryTests {

    @Autowired
    private ProductRepository repository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcTemplate jdbc;

    private Category category;

    @BeforeEach
    void createCategory() {
        category = categoryRepository.saveAndFlush(new Category("Bebidas", null));
    }

    private Product product(String sku, String price, int stock, int minStock) {
        return new Product(sku, "Agua 500 ml", null, new BigDecimal(price), stock, minStock, null, category);
    }

    @Test
    @DisplayName("guardar asigna id, versión 0, activo y fechas")
    void saveAssignsDefaults() {
        Product saved = repository.saveAndFlush(product("AGUA-500", "10.50", 20, 5));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getVersion()).isZero();
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getCreatedAt()).isNotNull().isEqualTo(saved.getUpdatedAt());
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(p -> assertThat(p.getPrice()).isEqualByComparingTo("10.50"));
    }

    @Test
    @DisplayName("el SKU es único")
    void skuIsUnique() {
        repository.saveAndFlush(product("AGUA-500", "10.50", 20, 5));

        assertThatThrownBy(() -> repository.saveAndFlush(product("AGUA-500", "9.00", 1, 0)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("uk_product_sku");
    }

    @Test
    @DisplayName("un SKU de un producto inactivo sigue ocupado")
    void inactiveProductKeepsItsSku() {
        Product saved = repository.saveAndFlush(product("AGUA-500", "10.50", 20, 5));
        saved.setActive(false);
        repository.saveAndFlush(saved);

        assertThat(repository.existsBySku("AGUA-500")).isTrue();
        // La aserción que falla va al final: tras una excepción de BD la sesión queda inservible.
        assertThatThrownBy(() -> repository.saveAndFlush(product("AGUA-500", "9.00", 1, 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest(name = "precio={0}, stock={1}, mínimo={2} viola {3}")
    @CsvSource({
            "-0.01, 1, 0, ck_product_price",
            "1.00, -1, 0, ck_product_stock",
            "1.00, 1, -1, ck_product_min_stock"
    })
    @DisplayName("los CHECK rechazan valores negativos")
    void checkConstraintsRejectNegatives(String price, int stock, int minStock, String constraint) {
        assertThatThrownBy(() -> repository.saveAndFlush(product("SKU-1", price, stock, minStock)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining(constraint);
    }

    @Test
    @DisplayName("el precio cero y el stock cero son válidos")
    void zeroIsAllowed() {
        Product saved = repository.saveAndFlush(product("GRATIS", "0.00", 0, 0));

        assertThat(saved.getId()).isNotNull();
    }

    @Test
    @DisplayName("la base redondea en silencio los decimales de más: el DTO debe validarlos")
    void databaseSilentlyRoundsExtraDecimals() {
        Product saved = repository.saveAndFlush(product("REDONDEO", "10.555", 1, 0));
        entityManager.clear();

        assertThat(repository.findById(saved.getId()).orElseThrow().getPrice()).isEqualByComparingTo("10.56");
    }

    @Test
    @DisplayName("la clave foránea rechaza una categoría inexistente")
    void foreignKeyRejectsUnknownCategory() {
        Category ghost = entityManager.getReference(Category.class, 999_999L);

        assertThatThrownBy(() -> repository.saveAndFlush(
                new Product("SIN-CAT", "Fantasma", null, BigDecimal.ONE, 1, 0, null, ghost)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("no se puede borrar una categoría que tiene productos (ON DELETE RESTRICT)")
    void categoryWithProductsCannotBeDeleted() {
        repository.saveAndFlush(product("AGUA-500", "10.50", 20, 5));
        // Sin clear, Hibernate detectaría en memoria que un Product gestionado apunta a la
        // categoría borrada (TransientPropertyValueException) y la base nunca llegaría a actuar.
        entityManager.clear();

        // deleteById solo encola el DELETE: hay que forzar el flush para que llegue a la base.
        assertThatThrownBy(() -> {
            categoryRepository.deleteById(category.getId());
            categoryRepository.flush();
        }).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("@Version se incrementa en cada actualización")
    void versionIncrementsOnUpdate() {
        Product saved = repository.saveAndFlush(product("AGUA-500", "10.50", 20, 5));
        assertThat(saved.getVersion()).isZero();

        saved.setName("Agua 1 L");
        repository.saveAndFlush(saved);

        assertThat(saved.getVersion()).isEqualTo(1L);
    }

    @Test
    @DisplayName("una actualización sobre una versión desfasada falla con bloqueo optimista")
    void staleUpdateFails() {
        Product saved = repository.saveAndFlush(product("AGUA-500", "10.50", 20, 5));
        entityManager.clear();

        // El usuario A lee el producto (versión 0)...
        Product readByA = repository.findById(saved.getId()).orElseThrow();
        // ...mientras otro usuario lo modifica y confirma (la versión pasa a 1).
        jdbc.update("UPDATE product SET name = 'Cambiado por B', version = version + 1 WHERE id = ?", saved.getId());

        // A intenta guardar con la versión 0: UPDATE ... WHERE id = ? AND version = 0 afecta 0 filas.
        readByA.setName("Cambiado por A");

        assertThatThrownBy(() -> repository.saveAndFlush(readByA))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }
}
