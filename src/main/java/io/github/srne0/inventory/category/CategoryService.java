package io.github.srne0.inventory.category;

import io.github.srne0.inventory.category.dto.CategoryRequest;
import io.github.srne0.inventory.category.dto.CategoryResponse;
import io.github.srne0.inventory.common.pagination.Pageables;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CategoryService {

    private final CategoryRepository repository;
    private final CategorySortValidator sortValidator;
    private final CategoryUsage usage;

    public CategoryService(CategoryRepository repository, CategorySortValidator sortValidator, CategoryUsage usage) {
        this.repository = repository;
        this.sortValidator = sortValidator;
        this.usage = usage;
    }

    public CategoryResponse create(CategoryRequest request) {
        String name = trim(request.name());
        if (repository.existsByNameIgnoreCase(name)) {
            throw new DuplicateCategoryNameException(name);
        }
        Category category = new Category(name, trim(request.description()));
        // Si dos peticiones pasan la comprobación a la vez, el índice único
        // lower(name) rechaza la segunda y el advice lo traduce a 409.
        return CategoryResponse.from(repository.save(category));
    }

    @Transactional(readOnly = true)
    public Page<CategoryResponse> list(Pageable pageable) {
        sortValidator.validate(pageable);
        return repository.findAll(Pageables.withIdTiebreaker(pageable)).map(CategoryResponse::from);
    }

    @Transactional(readOnly = true)
    public CategoryResponse get(Long id) {
        return CategoryResponse.from(find(id));
    }

    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = find(id);
        String name = trim(request.name());
        if (repository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new DuplicateCategoryNameException(name);
        }
        category.setName(name);
        category.setDescription(trim(request.description()));
        // Sin save(): la entidad está gestionada y Hibernate detecta el cambio.
        // El flush adelanta el UPDATE para que updatedAt (@PreUpdate) ya esté
        // asignado al construir la respuesta.
        repository.flush();
        return CategoryResponse.from(category);
    }

    public void delete(Long id) {
        Category category = find(id);
        long references = usage.countReferences(id);
        if (references > 0) {
            throw new CategoryHasProductsException(references);
        }
        // Si otra transacción inserta un producto tras la comprobación, la FK ON DELETE RESTRICT
        // rechaza el borrado y el advice lo traduce a 409.
        repository.delete(category);
    }

    private Category find(Long id) {
        return repository.findById(id).orElseThrow(() -> new CategoryNotFoundException(id));
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
