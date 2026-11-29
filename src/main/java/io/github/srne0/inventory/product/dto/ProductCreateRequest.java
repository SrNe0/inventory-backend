package io.github.srne0.inventory.product.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record ProductCreateRequest(
        @NotBlank(message = "El SKU es obligatorio")
        @Size(max = 50, message = "El SKU no puede superar los {max} caracteres")
        @Pattern(regexp = "^\\s*[A-Za-z0-9._-]+\\s*$",
                message = "El SKU solo puede contener letras, números, punto, guion y guion bajo")
        String sku,

        @NotBlank(message = "El nombre es obligatorio")
        @Size(max = 150, message = "El nombre no puede superar los {max} caracteres")
        String name,

        @Size(max = 500, message = "La descripción no puede superar los {max} caracteres")
        String description,

        @NotNull(message = "El precio es obligatorio")
        @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
        @Digits(integer = 10, fraction = 2,
                message = "El precio debe tener como máximo {integer} dígitos enteros y {fraction} decimales")
        BigDecimal price,

        @NotNull(message = "El stock inicial es obligatorio")
        @Min(value = 0, message = "El stock no puede ser negativo")
        Integer stock,

        @NotNull(message = "El stock mínimo es obligatorio")
        @Min(value = 0, message = "El stock mínimo no puede ser negativo")
        Integer minStock,

        @Size(max = 500, message = "La URL de la imagen no puede superar los {max} caracteres")
        @Pattern(regexp = "^https?://.+", message = "La URL de la imagen debe comenzar con http:// o https://")
        String imageUrl,

        @NotNull(message = "La categoría es obligatoria")
        Long categoryId
) {
}
