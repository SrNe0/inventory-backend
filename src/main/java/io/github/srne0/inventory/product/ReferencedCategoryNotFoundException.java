package io.github.srne0.inventory.product;

public class ReferencedCategoryNotFoundException extends RuntimeException {

    public ReferencedCategoryNotFoundException(Long categoryId) {
        super("La categoría con id " + categoryId + " no existe");
    }
}
