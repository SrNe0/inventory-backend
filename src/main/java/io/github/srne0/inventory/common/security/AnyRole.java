package io.github.srne0.inventory.common.security;

import io.github.srne0.inventory.common.openapi.ApiUnauthorized;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Operación abierta a cualquier usuario autenticado con un rol válido (administrador u
 * operador). No documenta 403: con solo estos dos roles, quien llega autenticado siempre puede.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
@ApiUnauthorized
public @interface AnyRole {
}
