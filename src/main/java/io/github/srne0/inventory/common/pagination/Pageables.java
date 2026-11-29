package io.github.srne0.inventory.common.pagination;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public final class Pageables {

    private Pageables() {
    }

    /**
     * Con empates en el campo de orden (p. ej. createdAt) PostgreSQL no garantiza el orden
     * entre filas iguales, y la paginación podría repetir o saltar filas. El id (único)
     * como último criterio hace el orden total.
     */
    public static Pageable withIdTiebreaker(Pageable pageable) {
        if (pageable.isUnpaged() || pageable.getSort().getOrderFor("id") != null) {
            return pageable;
        }
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                pageable.getSort().and(Sort.by("id")));
    }
}
