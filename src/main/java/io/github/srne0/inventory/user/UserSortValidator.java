package io.github.srne0.inventory.user;

import io.github.srne0.inventory.common.pagination.InvalidSortException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Campos por los que se puede ordenar el listado. NO incluye passwordHash: ordenar por un campo
 * oculto filtra información sobre su valor aunque nunca salga en la respuesta.
 */
@Component
public class UserSortValidator {

    private static final Set<String> ALLOWED = Set.of("id", "username", "role", "createdAt", "updatedAt");

    public void validate(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!ALLOWED.contains(order.getProperty())) {
                throw new InvalidSortException(order.getProperty(), ALLOWED);
            }
        }
    }
}
