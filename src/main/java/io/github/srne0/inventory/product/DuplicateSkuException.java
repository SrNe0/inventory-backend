package io.github.srne0.inventory.product;

public class DuplicateSkuException extends RuntimeException {

    public DuplicateSkuException(String sku, Long existingId, boolean inactive) {
        super(inactive
                ? "Ya existe un producto con el SKU \"" + sku + "\", pero está dado de baja. "
                        + "Reactívalo con POST /api/v1/products/" + existingId + "/reactivate"
                : "Ya existe un producto con el SKU \"" + sku + "\"");
    }
}
