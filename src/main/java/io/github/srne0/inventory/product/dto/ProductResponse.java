package io.github.srne0.inventory.product.dto;

import io.github.srne0.inventory.product.Product;

import java.math.BigDecimal;
import java.time.Instant;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String description,
        BigDecimal price,
        int stock,
        int minStock,
        String imageUrl,
        Long categoryId,
        String categoryName,
        boolean active,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {

    // Debe llamarse dentro de la transacción: category es LAZY.
    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getStock(),
                product.getMinStock(),
                product.getImageUrl(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                product.isActive(),
                product.getVersion(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }
}
