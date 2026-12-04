package io.github.srne0.inventory.product;

import io.github.srne0.inventory.product.dto.ProductFilter;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Condiciones componibles para filtrar productos. */
final class ProductSpecifications {

    private ProductSpecifications() {
    }

    /** Combina con AND solo los filtros presentes; sin ninguno no restringe nada. */
    static Specification<Product> from(ProductFilter filter) {
        List<Specification<Product>> conditions = new ArrayList<>();
        if (filter.name() != null && !filter.name().isBlank()) {
            conditions.add(nameContains(filter.name().trim()));
        }
        if (filter.categoryId() != null) {
            conditions.add(hasCategory(filter.categoryId()));
        }
        if (filter.active() != null) {
            conditions.add(isActive(filter.active()));
        }
        // lowStock es un interruptor: solo true filtra.
        if (Boolean.TRUE.equals(filter.lowStock())) {
            conditions.add(lowStock());
        }
        return Specification.allOf(conditions);
    }

    static Specification<Product> nameContains(String text) {
        String escaped = text.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        String pattern = "%" + escaped + "%";
        return (root, query, cb) -> cb.like(cb.lower(root.get("name")), pattern, '\\');
    }

    static Specification<Product> hasCategory(Long categoryId) {
        return (root, query, cb) -> cb.equal(root.get("category").get("id"), categoryId);
    }

    static Specification<Product> isActive(boolean active) {
        return (root, query, cb) -> cb.equal(root.get("active"), active);
    }

    // Compara dos columnas entre sí: algo que un método derivado findBy... no puede expresar.
    static Specification<Product> lowStock() {
        return (root, query, cb) -> cb.lessThanOrEqualTo(root.<Integer>get("stock"), root.<Integer>get("minStock"));
    }
}
