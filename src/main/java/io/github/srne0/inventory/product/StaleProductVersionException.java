package io.github.srne0.inventory.product;

public class StaleProductVersionException extends RuntimeException {

    public static final String MESSAGE =
            "El producto fue modificado por otra persona. Consúltalo de nuevo y aplica tus cambios sobre la versión vigente";

    public StaleProductVersionException() {
        super(MESSAGE);
    }
}
