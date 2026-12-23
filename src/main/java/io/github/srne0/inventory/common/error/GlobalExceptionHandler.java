package io.github.srne0.inventory.common.error;

import io.github.srne0.inventory.category.CategoryHasProductsException;
import io.github.srne0.inventory.category.CategoryNotFoundException;
import io.github.srne0.inventory.category.DuplicateCategoryNameException;
import io.github.srne0.inventory.common.pagination.InvalidSortException;
import io.github.srne0.inventory.product.DuplicateSkuException;
import io.github.srne0.inventory.product.ProductNotFoundException;
import io.github.srne0.inventory.product.ReferencedCategoryNotFoundException;
import io.github.srne0.inventory.product.StaleProductVersionException;
import io.github.srne0.inventory.user.DuplicateUsernameException;
import io.github.srne0.inventory.user.LastAdminException;
import io.github.srne0.inventory.user.UserNotFoundException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public record FieldError(String field, String message) {
    }

    @ExceptionHandler(CategoryNotFoundException.class)
    public ProblemDetail handleCategoryNotFound(CategoryNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(InvalidSortException.class)
    public ProblemDetail handleInvalidSort(InvalidSortException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(UserNotFoundException.class)
    public ProblemDetail handleUserNotFound(UserNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(DuplicateUsernameException.class)
    public ProblemDetail handleDuplicateUsername(DuplicateUsernameException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(LastAdminException.class)
    public ProblemDetail handleLastAdmin(LastAdminException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(ProductNotFoundException.class)
    public ProblemDetail handleProductNotFound(ProductNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(DuplicateSkuException.class)
    public ProblemDetail handleDuplicateSku(DuplicateSkuException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(StaleProductVersionException.class)
    public ProblemDetail handleStaleProductVersion(StaleProductVersionException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    // Segunda red del bloqueo optimista: dos peticiones con la misma versión a la vez.
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLocking(ObjectOptimisticLockingFailureException ex) {
        log.warn("Conflicto de bloqueo optimista", ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, StaleProductVersionException.MESSAGE);
    }

    // Falta el token, o es inválido o está caducado. Se llega aquí desde SecurityProblemHandler
    // (los filtros rechazan antes de que haya controlador). No se explica el motivo exacto.
    @ExceptionHandler({InsufficientAuthenticationException.class, OAuth2AuthenticationException.class})
    public ProblemDetail handleAuthenticationRequired(AuthenticationException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED,
                "Autenticación requerida: envía un token válido en la cabecera Authorization");
    }

    // El usuario está autenticado pero su rol no permite la operación. No se nombran roles.
    @ExceptionHandler(AccessDeniedException.class)
    public ProblemDetail handleAccessDenied(AccessDeniedException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "No tienes permiso para realizar esta operación");
    }

    // Siempre el mismo mensaje: usuario inexistente, contraseña incorrecta o usuario inactivo
    // no se pueden distinguir desde fuera.
    @ExceptionHandler(AuthenticationException.class)
    public ProblemDetail handleAuthentication(AuthenticationException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Credenciales inválidas");
    }

    @ExceptionHandler(ConcurrencyFailureException.class)
    public ProblemDetail handleConcurrencyFailure(ConcurrencyFailureException ex) {
        log.warn("Fallo de concurrencia en la base de datos", ex);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "Conflicto de concurrencia al procesar la operación. Inténtalo de nuevo"
        );
    }

    @ExceptionHandler(ReferencedCategoryNotFoundException.class)
    public ProblemDetail handleReferencedCategoryNotFound(ReferencedCategoryNotFoundException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
    }

    @ExceptionHandler(CategoryHasProductsException.class)
    public ProblemDetail handleCategoryHasProducts(CategoryHasProductsException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(DuplicateCategoryNameException.class)
    public ProblemDetail handleDuplicateCategoryName(DuplicateCategoryNameException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    // Red de seguridad (p. ej. carrera sobre el índice único). Cubre cualquier
    // restricción de la BD (única, NOT NULL, longitud), no solo duplicados: la
    // causa real se registra aquí y al cliente solo le llega un detalle genérico.
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        log.warn("Violación de integridad en la base de datos", ex);
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.CONFLICT,
                "La operación viola una restricción de integridad"
        );
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, "La petición tiene campos inválidos");
        List<FieldError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(),
                        error.isBindingFailure() ? "El valor no es válido" : error.getDefaultMessage()))
                .toList();
        problem.setProperty("errors", errors);
        return createResponseEntity(problem, headers, status, request);
    }
}
