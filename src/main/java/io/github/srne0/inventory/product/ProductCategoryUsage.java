package io.github.srne0.inventory.product;

import io.github.srne0.inventory.category.CategoryUsage;
import org.springframework.stereotype.Component;

/**
 * Adaptador: responde el puerto CategoryUsage contando productos.
 */
@Component
class ProductCategoryUsage implements CategoryUsage {

    private final ProductRepository productRepository;

    ProductCategoryUsage(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public long countReferences(Long categoryId) {
        return productRepository.countByCategoryId(categoryId);
    }
}
