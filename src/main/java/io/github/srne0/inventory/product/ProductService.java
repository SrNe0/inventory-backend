package io.github.srne0.inventory.product;

import io.github.srne0.inventory.category.Category;
import io.github.srne0.inventory.category.CategoryRepository;
import io.github.srne0.inventory.common.pagination.Pageables;
import io.github.srne0.inventory.product.dto.ProductCreateRequest;
import io.github.srne0.inventory.product.dto.ProductFilter;
import io.github.srne0.inventory.product.dto.ProductResponse;
import io.github.srne0.inventory.product.dto.ProductUpdateRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Objects;

@Service
@Transactional
public class ProductService {

    private final ProductRepository repository;
    private final CategoryRepository categoryRepository;
    private final ProductSortValidator sortValidator;

    public ProductService(ProductRepository repository, CategoryRepository categoryRepository,
                          ProductSortValidator sortValidator) {
        this.repository = repository;
        this.categoryRepository = categoryRepository;
        this.sortValidator = sortValidator;
    }

    public ProductResponse create(ProductCreateRequest request) {
        String sku = normalizeSku(request.sku());
        repository.findBySku(sku).ifPresent(existing -> {
            throw new DuplicateSkuException(sku, existing.getId(), !existing.isActive());
        });
        Category category = findCategory(request.categoryId());

        Product product = new Product(sku, trim(request.name()), trim(request.description()), request.price(),
                request.stock(), request.minStock(), trim(request.imageUrl()), category);
        // Si dos peticiones pasan la comprobación a la vez, el índice único del SKU rechaza
        // la segunda y el advice lo traduce a 409.
        return ProductResponse.from(repository.save(product));
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> list(ProductFilter filter, Pageable pageable) {
        sortValidator.validate(pageable);
        return repository.findAll(ProductSpecifications.from(filter), Pageables.withIdTiebreaker(pageable))
                .map(ProductResponse::from);
    }

    @Transactional(readOnly = true)
    public ProductResponse get(Long id) {
        return ProductResponse.from(find(id));
    }

    public ProductResponse update(Long id, ProductUpdateRequest request) {
        Product product = find(id);
        // Se compara la versión que el cliente tenía en pantalla con la vigente: así el
        // bloqueo optimista cubre todo el tiempo que el formulario estuvo abierto.
        if (!Objects.equals(product.getVersion(), request.version())) {
            throw new StaleProductVersionException();
        }
        Category category = findCategory(request.categoryId());

        product.setName(trim(request.name()));
        product.setDescription(trim(request.description()));
        product.setPrice(request.price());
        product.setMinStock(request.minStock());
        product.setImageUrl(trim(request.imageUrl()));
        product.setCategory(category);
        // El flush adelanta el UPDATE: si otra petición ganó la carrera por milisegundos,
        // @Version lo detecta aquí, y la respuesta ya lleva la versión y updatedAt nuevos.
        repository.flush();
        return ProductResponse.from(product);
    }

    /** Baja lógica e idempotente: dar de baja un producto ya inactivo no es un error. */
    public void deactivate(Long id) {
        Product product = find(id);
        if (product.isActive()) {
            product.setActive(false);
        }
    }

    public ProductResponse reactivate(Long id) {
        Product product = find(id);
        if (!product.isActive()) {
            product.setActive(true);
            repository.flush();
        }
        return ProductResponse.from(product);
    }

    private Product find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
    }

    private Category findCategory(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ReferencedCategoryNotFoundException(categoryId));
    }

    private static String normalizeSku(String sku) {
        return sku.trim().toUpperCase(Locale.ROOT);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
