package io.github.srne0.inventory.user;

public class DuplicateUsernameException extends RuntimeException {

    public DuplicateUsernameException(String username) {
        super("Ya existe un usuario con el nombre \"" + username + "\"");
    }
}
