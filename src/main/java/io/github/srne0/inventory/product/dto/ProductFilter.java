package io.github.srne0.inventory.product.dto;

import io.swagger.v3.oas.annotations.Parameter;

/** Filtros opcionales y combinables de GET /api/v1/products. Un componente null no filtra. */
public record ProductFilter(
        @Parameter(description = "Texto contenido en el nombre, sin distinguir mayúsculas")
        String name,

        @Parameter(description = "Id de la categoría")
        Long categoryId,

        @Parameter(description = "true: solo activos; false: solo dados de baja; sin valor: todos")
        Boolean active,

        @Parameter(description = "true: solo productos con stock menor o igual al mínimo; otro valor no filtra")
        Boolean lowStock
) {

    public static ProductFilter none() {
        return new ProductFilter(null, null, null, null);
    }
}
