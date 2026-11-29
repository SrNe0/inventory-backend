package io.github.srne0.inventory.product;

public class ProductNotFoundException extends RuntimeException {

    public ProductNotFoundException(Long id) {
        super("No existe un producto con id " + id);
    }
}
