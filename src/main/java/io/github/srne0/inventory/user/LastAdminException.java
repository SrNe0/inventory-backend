package io.github.srne0.inventory.user;

public class LastAdminException extends RuntimeException {

    public LastAdminException() {
        super("No se puede dar de baja al último administrador activo: nadie podría volver a gestionar los usuarios");
    }
}
