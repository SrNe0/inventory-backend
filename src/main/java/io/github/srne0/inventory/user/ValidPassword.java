package io.github.srne0.inventory.user;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * La contraseña cumple {@link PasswordPolicy} (mínimo 12 caracteres, máximo 72 bytes en UTF-8).
 * Al ser una restricción de Bean Validation, el error sale por campo en "errors", igual que
 * el resto de validaciones, y el frontend puede pintarlo junto al campo.
 */
@Documented
@Constraint(validatedBy = ValidPasswordValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPassword {

    String message() default "La contraseña no es válida";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
