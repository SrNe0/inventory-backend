package io.github.srne0.inventory.category;

public class CategoryHasProductsException extends RuntimeException {

    public CategoryHasProductsException(long productCount) {
        super("No se puede eliminar la categoría porque tiene "
                + (productCount == 1 ? "1 producto asociado" : productCount + " productos asociados")
                + " (los dados de baja también cuentan)");
    }
}
