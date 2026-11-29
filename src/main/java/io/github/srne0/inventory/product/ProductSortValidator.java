package io.github.srne0.inventory.product;

import io.github.srne0.inventory.common.pagination.InvalidSortException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.Set;

@Component
public class ProductSortValidator {

    private static final Set<String> ALLOWED = Set.of("id", "sku", "name", "price", "createdAt", "updatedAt");

    public void validate(Pageable pageable) {
        for (Sort.Order order : pageable.getSort()) {
            if (!ALLOWED.contains(order.getProperty())) {
                throw new InvalidSortException(order.getProperty(), ALLOWED);
            }
        }
    }
}
