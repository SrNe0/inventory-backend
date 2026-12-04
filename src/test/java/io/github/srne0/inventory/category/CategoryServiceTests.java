package io.github.srne0.inventory.category;

import io.github.srne0.inventory.category.dto.CategoryRequest;
import io.github.srne0.inventory.category.dto.CategoryResponse;
import io.github.srne0.inventory.common.pagination.InvalidSortException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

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
class CategoryServiceTests {

    @Mock
    private CategoryRepository repository;

    @Mock
    private CategoryUsage usage;

    private CategoryService service() {
        return new CategoryService(repository, new CategorySortValidator(), usage);
    }

    @Test
    @DisplayName("create recorta los espacios del nombre y la descripción")
    void createTrimsFields() {
        when(repository.save(any(Category.class))).thenAnswer(i -> i.getArgument(0));

        service().create(new CategoryRequest("  Bebidas ", " Líquidos  "));

        ArgumentCaptor<Category> captor = ArgumentCaptor.forClass(Category.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Bebidas");
        assertThat(captor.getValue().getDescription()).isEqualTo("Líquidos");
    }

    @Test
    @DisplayName("create deja la descripción en null si no viene")
    void createKeepsNullDescription() {
        when(repository.save(any(Category.class))).thenAnswer(i -> i.getArgument(0));

        CategoryResponse response = service().create(new CategoryRequest("Snacks", null));

        assertThat(response.description()).isNull();
    }

    @Test
    @DisplayName("update recorta los espacios")
    void updateTrimsFields() {
        Category existing = new Category("Viejo", null);
        when(repository.findById(1L)).thenReturn(Optional.of(existing));

        service().update(1L, new CategoryRequest(" Nuevo ", null));

        assertThat(existing.getName()).isEqualTo("Nuevo");
    }

    @Test
    @DisplayName("get de un id inexistente lanza CategoryNotFoundException")
    void getMissingThrows() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().get(99L)).isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    @DisplayName("delete de un id inexistente lanza CategoryNotFoundException")
    void deleteMissingThrows() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().delete(99L)).isInstanceOf(CategoryNotFoundException.class);
    }

    @Test
    @DisplayName("delete de una categoría en uso lanza CategoryHasProductsException y no borra")
    void deleteInUseThrows() {
        when(repository.findById(1L)).thenReturn(Optional.of(new Category("Bebidas", null)));
        when(usage.countReferences(1L)).thenReturn(3L);

        assertThatThrownBy(() -> service().delete(1L))
                .isInstanceOf(CategoryHasProductsException.class)
                .hasMessage("No se puede eliminar la categoría porque tiene 3 productos asociados "
                        + "(los dados de baja también cuentan)");

        verify(repository, never()).delete(any(Category.class));
    }

    @Test
    @DisplayName("con una sola referencia el mensaje va en singular")
    void deleteInUseSingular() {
        when(repository.findById(1L)).thenReturn(Optional.of(new Category("Bebidas", null)));
        when(usage.countReferences(1L)).thenReturn(1L);

        assertThatThrownBy(() -> service().delete(1L)).hasMessageContaining("1 producto asociado ");
    }

    @Test
    @DisplayName("delete de una categoría sin referencias la borra")
    void deleteUnused() {
        Category category = new Category("Bebidas", null);
        when(repository.findById(1L)).thenReturn(Optional.of(category));
        when(usage.countReferences(1L)).thenReturn(0L);

        service().delete(1L);

        verify(repository).delete(category);
    }

    @Test
    @DisplayName("create con un nombre ya usado lanza DuplicateCategoryNameException y no guarda")
    void createDuplicateThrows() {
        when(repository.existsByNameIgnoreCase("Bebidas")).thenReturn(true);

        assertThatThrownBy(() -> service().create(new CategoryRequest(" Bebidas ", null)))
                .isInstanceOf(DuplicateCategoryNameException.class);

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("list devuelve la página mapeada a DTOs")
    void listMapsToDtos() {
        PageRequest pageable = PageRequest.of(0, 20, Sort.by("name"));
        when(repository.findAll(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new Category("Bebidas", null)), pageable, 1));

        Page<CategoryResponse> page = service().list(pageable);

        assertThat(page.getTotalElements()).isEqualTo(1);
        assertThat(page.getContent()).extracting(CategoryResponse::name).containsExactly("Bebidas");
    }

    @Test
    @DisplayName("list añade el id como último criterio de orden")
    void listAddsIdTiebreaker() {
        when(repository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        service().list(PageRequest.of(2, 10, Sort.by(Sort.Direction.DESC, "createdAt")));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(2);
        assertThat(captor.getValue().getPageSize()).isEqualTo(10);
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("createdAt", "id");
        assertThat(captor.getValue().getSort().getOrderFor("createdAt").isDescending()).isTrue();
    }

    @Test
    @DisplayName("list no duplica el id si ya se ordena por él")
    void listKeepsExplicitIdOrder() {
        when(repository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        service().list(PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "id")));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty)).containsExactly("id");
        assertThat(captor.getValue().getSort().getOrderFor("id").isDescending()).isTrue();
    }

    @Test
    @DisplayName("list con un orden no permitido lanza InvalidSortException sin consultar la BD")
    void listInvalidSortThrows() {
        PageRequest pageable = PageRequest.of(0, 20, Sort.by("password"));

        assertThatThrownBy(() -> service().list(pageable)).isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("update con el nombre de otra categoría lanza DuplicateCategoryNameException")
    void updateDuplicateThrows() {
        when(repository.findById(1L)).thenReturn(Optional.of(new Category("Viejo", null)));
        when(repository.existsByNameIgnoreCaseAndIdNot("Bebidas", 1L)).thenReturn(true);

        assertThatThrownBy(() -> service().update(1L, new CategoryRequest("Bebidas", null)))
                .isInstanceOf(DuplicateCategoryNameException.class);
    }
}
