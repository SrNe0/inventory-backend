package io.github.srne0.inventory.product;

import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import io.github.srne0.inventory.common.pagination.InvalidSortException;
import io.github.srne0.inventory.product.dto.ProductCreateRequest;
import io.github.srne0.inventory.product.dto.ProductFilter;
import io.github.srne0.inventory.product.dto.ProductResponse;
import io.github.srne0.inventory.product.dto.ProductUpdateRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTests {

    @Mock
    private ProductRepository repository;

    @Mock
    private CategoryRepository categoryRepository;

    private final Category category = new Category("Bebidas", null);

    private ProductService service() {
        return new ProductService(repository, categoryRepository, new ProductSortValidator());
    }

    private Product existing(boolean active, long version) {
        Product product = new Product("AB-1", "Agua", null, new BigDecimal("10.00"), 5, 1, null, category);
        ReflectionTestUtils.setField(product, "id", 5L);
        ReflectionTestUtils.setField(product, "version", version);
        product.setActive(active);
        return product;
    }

    private ProductUpdateRequest update(Long version) {
        return new ProductUpdateRequest(" Agua 1 L ", " Botella ", new BigDecimal("12.50"), 3,
                null, 1L, version);
    }

    @Test
    @DisplayName("create normaliza el SKU (sin espacios y en mayúsculas) y recorta el texto")
    void createNormalizesSku() {
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));
        when(repository.save(any(Product.class))).thenAnswer(i -> i.getArgument(0));

        ProductResponse response = service().create(new ProductCreateRequest(
                "  ab-1 ", " Agua ", " Sin gas ", new BigDecimal("10.50"), 20, 5, null, 1L));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getSku()).isEqualTo("AB-1");
        assertThat(captor.getValue().getName()).isEqualTo("Agua");
        assertThat(captor.getValue().getDescription()).isEqualTo("Sin gas");
        assertThat(captor.getValue().getStock()).isEqualTo(20);
        assertThat(response.sku()).isEqualTo("AB-1");
    }

    @Test
    @DisplayName("create con un SKU activo ya usado lanza DuplicateSkuException y no guarda")
    void createDuplicateActiveSku() {
        when(repository.findBySku("AB-1")).thenReturn(Optional.of(existing(true, 0)));

        assertThatThrownBy(() -> service().create(new ProductCreateRequest(
                "ab-1", "Agua", null, BigDecimal.ONE, 1, 0, null, 1L)))
                .isInstanceOf(DuplicateSkuException.class)
                .hasMessage("Ya existe un producto con el SKU \"AB-1\"");

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("create con el SKU de un producto inactivo explica cómo reactivarlo")
    void createDuplicateInactiveSku() {
        when(repository.findBySku("AB-1")).thenReturn(Optional.of(existing(false, 0)));

        assertThatThrownBy(() -> service().create(new ProductCreateRequest(
                "AB-1", "Agua", null, BigDecimal.ONE, 1, 0, null, 1L)))
                .isInstanceOf(DuplicateSkuException.class)
                .hasMessageContaining("dado de baja")
                .hasMessageContaining("/api/v1/products/5/reactivate");
    }

    @Test
    @DisplayName("create con una categoría inexistente lanza ReferencedCategoryNotFoundException")
    void createUnknownCategory() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().create(new ProductCreateRequest(
                "AB-1", "Agua", null, BigDecimal.ONE, 1, 0, null, 99L)))
                .isInstanceOf(ReferencedCategoryNotFoundException.class);

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("update con una versión desfasada lanza StaleProductVersionException y no toca nada")
    void updateStaleVersion() {
        Product product = existing(true, 3);
        when(repository.findById(5L)).thenReturn(Optional.of(product));

        assertThatThrownBy(() -> service().update(5L, update(2L)))
                .isInstanceOf(StaleProductVersionException.class);

        assertThat(product.getName()).isEqualTo("Agua");
        verify(repository, never()).flush();
        verifyNoInteractions(categoryRepository);
    }

    @Test
    @DisplayName("update con la versión vigente aplica los cambios y no modifica sku ni stock")
    void updateAppliesChanges() {
        Product product = existing(true, 3);
        when(repository.findById(5L)).thenReturn(Optional.of(product));
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(category));

        service().update(5L, update(3L));

        assertThat(product.getName()).isEqualTo("Agua 1 L");
        assertThat(product.getDescription()).isEqualTo("Botella");
        assertThat(product.getPrice()).isEqualByComparingTo("12.50");
        assertThat(product.getMinStock()).isEqualTo(3);
        assertThat(product.getSku()).isEqualTo("AB-1");
        assertThat(product.getStock()).isEqualTo(5);
        verify(repository).flush();
    }

    @Test
    @DisplayName("update con una categoría inexistente lanza ReferencedCategoryNotFoundException")
    void updateUnknownCategory() {
        when(repository.findById(5L)).thenReturn(Optional.of(existing(true, 0)));
        when(categoryRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().update(5L, update(0L)))
                .isInstanceOf(ReferencedCategoryNotFoundException.class);
    }

    @Test
    @DisplayName("update de un id inexistente lanza ProductNotFoundException")
    void updateMissing() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().update(99L, update(0L)))
                .isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    @DisplayName("deactivate hace la baja lógica y es idempotente")
    void deactivateIsIdempotent() {
        Product product = existing(true, 0);
        when(repository.findById(5L)).thenReturn(Optional.of(product));

        service().deactivate(5L);
        assertThat(product.isActive()).isFalse();

        service().deactivate(5L);
        assertThat(product.isActive()).isFalse();
    }

    @Test
    @DisplayName("deactivate de un id inexistente lanza ProductNotFoundException")
    void deactivateMissing() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().deactivate(99L)).isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    @DisplayName("reactivate vuelve a activar un producto inactivo")
    void reactivateInactive() {
        Product product = existing(false, 0);
        when(repository.findById(5L)).thenReturn(Optional.of(product));

        ProductResponse response = service().reactivate(5L);

        assertThat(product.isActive()).isTrue();
        assertThat(response.active()).isTrue();
        verify(repository).flush();
    }

    @Test
    @DisplayName("reactivate de un producto ya activo no hace nada")
    void reactivateActiveIsNoop() {
        when(repository.findById(5L)).thenReturn(Optional.of(existing(true, 0)));

        service().reactivate(5L);

        verify(repository, never()).flush();
    }

    @Test
    @DisplayName("list añade el id como último criterio de orden")
    void listAddsIdTiebreaker() {
        when(repository.findAll(org.mockito.ArgumentMatchers.<Specification<Product>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service().list(ProductFilter.none(), PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "price")));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(org.mockito.ArgumentMatchers.<Specification<Product>>any(), captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("price", "id");
    }

    @Test
    @DisplayName("list con un orden no permitido lanza InvalidSortException sin consultar la BD")
    void listInvalidSort() {
        assertThatThrownBy(() -> service().list(ProductFilter.none(), PageRequest.of(0, 10, Sort.by("stock"))))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(repository);
    }
}
