package io.github.srne0.inventory.product;

import io.github.srne0.inventory.AuthenticatedMockMvcConfiguration;
import io.github.srne0.inventory.TestcontainersConfiguration;
import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import io.github.srne0.inventory.category.CategoryUsage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fuerza de forma determinista el peor momento de la carrera: la comprobación previa
 * responde "sin referencias" aunque ya hay un producto. Solo queda la clave foránea.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthenticatedMockMvcConfiguration.class})
class CategoryDeletionSafetyNetTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @MockitoBean
    private CategoryUsage usage;

    @AfterEach
    void cleanUp() {
        productRepository.deleteAll();
        categoryRepository.deleteAll();
    }

    @Test
    @DisplayName("si la comprobación previa falla, la FK impide el borrado y responde 409")
    void foreignKeyIsTheSafetyNet() throws Exception {
        Category category = categoryRepository.save(new Category("Bebidas", null));
        productRepository.save(new Product("A", "Agua", null, BigDecimal.ONE, 1, 0, null, category));
        when(usage.countReferences(category.getId())).thenReturn(0L);

        mockMvc.perform(delete("/api/v1/categories/" + category.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("La operación viola una restricción de integridad"));

        assertThat(categoryRepository.existsById(category.getId())).isTrue();
        assertThat(productRepository.count()).isEqualTo(1);
    }
}
