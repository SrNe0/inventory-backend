package io.github.srne0.inventory.category;

/**
 * Puerto: lo que el paquete category necesita saber sobre quién usa una categoría,
 * sin conocer a los productos.
 */
public interface CategoryUsage {

    long countReferences(Long categoryId);
}
