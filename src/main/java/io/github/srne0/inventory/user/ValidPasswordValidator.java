package io.github.srne0.inventory.user;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ValidPasswordValidator implements ConstraintValidator<ValidPassword, String> {

    @Override
    public boolean isValid(String password, ConstraintValidatorContext context) {
        String violation = PasswordPolicy.violation(password);
        if (violation == null) {
            return true;
        }
        // El motivo concreto (muy corta, demasiados bytes...) sustituye al mensaje genérico.
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(violation).addConstraintViolation();
        return false;
    }
}
