package io.github.srne0.inventory.common.security;

import io.github.srne0.inventory.common.openapi.ApiForbidden;
import io.github.srne0.inventory.common.openapi.ApiUnauthorized;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Operación reservada a los administradores. Aplica la regla Y documenta los 401 y 403 en
 * OpenAPI en un solo sitio, para que la documentación no pueda desviarse de la regla.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasRole('ADMIN')")
@ApiUnauthorized
@ApiForbidden
public @interface AdminOnly {
}
