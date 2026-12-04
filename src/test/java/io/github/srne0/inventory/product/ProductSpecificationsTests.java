package io.github.srne0.inventory.product;

import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import io.github.srne0.inventory.product.dto.ProductFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class ProductSpecificationsTests {

    @Autowired
    private ProductRepository repository;

    @Autowired
    private CategoryRepository categoryRepository;

    private Category drinks;
    private Category snacks;

    @BeforeEach
    void createProducts() {
        drinks = categoryRepository.save(new Category("Bebidas", null));
        snacks = categoryRepository.save(new Category("Snacks", null));
        save("AGUA", "Agua mineral", 10, 5, true, drinks);
        save("JUGO", "Jugo 100% natural", 3, 3, true, drinks);        // stock == mínimo
        save("PAPAS", "Papas fritas", 1, 4, false, snacks);           // bajo y dado de baja
        save("MANI", "Maní salado", 50, 4, true, snacks);
    }

    private void save(String sku, String name, int stock, int minStock, boolean active, Category category) {
        Product product = new Product(sku, name, null, BigDecimal.ONE, stock, minStock, null, category);
        product.setActive(active);
        repository.saveAndFlush(product);
    }

    private List<String> skus(ProductFilter filter) {
        return repository.findAll(ProductSpecifications.from(filter)).stream()
                .map(Product::getSku).sorted().toList();
    }

    @Test
    @DisplayName("sin filtros devuelve todos, incluidos los dados de baja")
    void noFilters() {
        assertThat(skus(ProductFilter.none())).containsExactly("AGUA", "JUGO", "MANI", "PAPAS");
    }

    @Test
    @DisplayName("filtra por categoría")
    void byCategory() {
        assertThat(skus(new ProductFilter(null, drinks.getId(), null, null))).containsExactly("AGUA", "JUGO");
    }

    @Test
    @DisplayName("active=true devuelve solo activos y active=false solo las bajas")
    void byActive() {
        assertThat(skus(new ProductFilter(null, null, true, null))).containsExactly("AGUA", "JUGO", "MANI");
        assertThat(skus(new ProductFilter(null, null, false, null))).containsExactly("PAPAS");
    }

    @Test
    @DisplayName("lowStock=true incluye el límite stock == mínimo")
    void lowStockIncludesTheLimit() {
        assertThat(skus(new ProductFilter(null, null, null, true))).containsExactly("JUGO", "PAPAS");
    }

    @Test
    @DisplayName("lowStock=false no filtra")
    void lowStockFalseDoesNotFilter() {
        assertThat(skus(new ProductFilter(null, null, null, false))).hasSize(4);
    }

    @Test
    @DisplayName("los filtros se combinan con AND")
    void combined() {
        assertThat(skus(new ProductFilter(null, snacks.getId(), false, true))).containsExactly("PAPAS");
        assertThat(skus(new ProductFilter(null, snacks.getId(), true, true))).isEmpty();
    }

    @Test
    @DisplayName("un nombre en blanco se ignora")
    void blankNameIsIgnored() {
        assertThat(skus(new ProductFilter("   ", null, null, null))).hasSize(4);
    }

    @Nested
    @DisplayName("filtro por nombre")
    class ByName {

        @Test
        @DisplayName("busca texto contenido, sin distinguir mayúsculas y sin espacios sobrantes")
        void containsIgnoringCase() {
            assertThat(skus(new ProductFilter("  AGUA ", null, null, null))).containsExactly("AGUA");
            assertThat(skus(new ProductFilter("a", null, null, null))).hasSize(4);
        }

        @Test
        @DisplayName("% es literal: no significa cualquier cosa")
        void percentIsLiteral() {
            assertThat(skus(new ProductFilter("100%", null, null, null))).containsExactly("JUGO");
            assertThat(skus(new ProductFilter("%", null, null, null))).containsExactly("JUGO");
        }

        @Test
        @DisplayName("_ es literal: no significa un carácter cualquiera")
        void underscoreIsLiteral() {
            assertThat(skus(new ProductFilter("_", null, null, null))).isEmpty();
            save("GUION", "Caja_grande", 1, 0, true, drinks);
            assertThat(skus(new ProductFilter("_", null, null, null))).containsExactly("GUION");
        }

        @Test
        @DisplayName("la barra invertida es literal")
        void backslashIsLiteral() {
            save("BARRA", "Tornillo 1\\2", 1, 0, true, drinks);

            assertThat(skus(new ProductFilter("1\\2", null, null, null))).containsExactly("BARRA");
            assertThat(skus(new ProductFilter("\\", null, null, null))).containsExactly("BARRA");
        }

        @Test
        @DisplayName("se combina con los demás filtros")
        void combinesWithOtherFilters() {
            assertThat(skus(new ProductFilter("pa", snacks.getId(), false, null))).containsExactly("PAPAS");
        }
    }
}
