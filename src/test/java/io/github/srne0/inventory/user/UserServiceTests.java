package io.github.srne0.inventory.user;

import io.github.srne0.inventory.common.pagination.InvalidSortException;
import io.github.srne0.inventory.user.dto.UserCreateRequest;
import io.github.srne0.inventory.user.dto.UserResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTests {

    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ012345";

    @Mock
    private UserRepository repository;

    @Mock
    private PasswordEncoder encoder;

    private UserService service() {
        return new UserService(repository, encoder, new UserSortValidator());
    }

    private static User user(long id, String name, Role role, boolean active) {
        User user = new User(name, HASH, role);
        ReflectionTestUtils.setField(user, "id", id);
        user.setActive(active);
        return user;
    }

    @Test
    @DisplayName("create guarda solo el hash y recorta el nombre")
    void createStoresOnlyTheHash() {
        when(encoder.encode("una-clave-larga-y-correcta")).thenReturn(HASH);
        when(repository.save(any(User.class))).thenAnswer(i -> i.getArgument(0));

        UserResponse response = service().create(new UserCreateRequest(" ana.perez ", "una-clave-larga-y-correcta", Role.OPERATOR));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getUsername()).isEqualTo("ana.perez");
        assertThat(captor.getValue().getPasswordHash()).isEqualTo(HASH).isNotEqualTo("una-clave-larga-y-correcta");
        assertThat(response.username()).isEqualTo("ana.perez");
        assertThat(response.role()).isEqualTo(Role.OPERATOR);
    }

    @Test
    @DisplayName("create con un nombre ya usado lanza DuplicateUsernameException y no cifra ni guarda")
    void createDuplicate() {
        when(repository.existsByUsernameIgnoreCase("Ana")).thenReturn(true);

        assertThatThrownBy(() -> service().create(new UserCreateRequest("Ana", "una-clave-larga-y-correcta", Role.ADMIN)))
                .isInstanceOf(DuplicateUsernameException.class);

        verify(repository, never()).save(any());
        verifyNoInteractions(encoder);
    }

    @Test
    @DisplayName("get de un id inexistente lanza UserNotFoundException")
    void getMissing() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().get(99L)).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    @DisplayName("list añade el id como último criterio de orden")
    void listAddsTiebreaker() {
        when(repository.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        service().list(PageRequest.of(0, 10, Sort.by("username")));

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(captor.capture());
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty)).containsExactly("username", "id");
    }

    @Test
    @DisplayName("list rechaza ordenar por passwordHash sin consultar la base")
    void listRejectsPasswordHash() {
        assertThatThrownBy(() -> service().list(PageRequest.of(0, 10, Sort.by("passwordHash"))))
                .isInstanceOf(InvalidSortException.class)
                .hasMessageNotContaining("passwordHash\" es")
                .hasMessageContaining("createdAt, id, role, updatedAt, username");

        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("deactivate de un operador lo da de baja sin bloquear a los administradores")
    void deactivateOperator() {
        User operator = user(2, "operador", Role.OPERATOR, true);
        when(repository.findById(2L)).thenReturn(Optional.of(operator));

        service().deactivate(2L);

        assertThat(operator.isActive()).isFalse();
        verify(repository, never()).findActiveByRoleForUpdate(any());
    }

    @Test
    @DisplayName("deactivate es idempotente con un usuario ya inactivo")
    void deactivateIsIdempotent() {
        User operator = user(2, "operador", Role.OPERATOR, false);
        when(repository.findById(2L)).thenReturn(Optional.of(operator));

        service().deactivate(2L);

        assertThat(operator.isActive()).isFalse();
    }

    @Test
    @DisplayName("deactivate de un administrador cuando hay otro activo lo da de baja")
    void deactivateAdminWhenAnotherRemains() {
        User a = user(1, "a", Role.ADMIN, true);
        User b = user(2, "b", Role.ADMIN, true);
        when(repository.findById(2L)).thenReturn(Optional.of(b));
        when(repository.findActiveByRoleForUpdate(Role.ADMIN)).thenReturn(List.of(a, b));

        service().deactivate(2L);

        assertThat(b.isActive()).isFalse();
        assertThat(a.isActive()).isTrue();
    }

    @Test
    @DisplayName("deactivate del último administrador activo lanza LastAdminException, también si es uno mismo")
    void deactivateLastAdmin() {
        User only = user(1, "unico", Role.ADMIN, true);
        when(repository.findById(1L)).thenReturn(Optional.of(only));
        when(repository.findActiveByRoleForUpdate(Role.ADMIN)).thenReturn(List.of(only));

        assertThatThrownBy(() -> service().deactivate(1L)).isInstanceOf(LastAdminException.class);

        assertThat(only.isActive()).isTrue();
    }

    @Test
    @DisplayName("si otra transacción lo dio de baja mientras se esperaba el bloqueo, no hace nada ni falla")
    void deactivateWhenAlreadyDeactivatedByAnotherTransaction() {
        User stale = user(2, "b", Role.ADMIN, true);        // lo que se leyó antes de esperar
        User remaining = user(1, "a", Role.ADMIN, true);
        when(repository.findById(2L)).thenReturn(Optional.of(stale));
        // Tras obtener el bloqueo, la lista fresca ya no incluye a "b".
        when(repository.findActiveByRoleForUpdate(Role.ADMIN)).thenReturn(List.of(remaining));

        service().deactivate(2L);

        assertThat(remaining.isActive()).isTrue();
    }

    @Test
    @DisplayName("deactivate de un id inexistente lanza UserNotFoundException")
    void deactivateMissing() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().deactivate(99L)).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    @DisplayName("reactivate vuelve a activar un usuario inactivo")
    void reactivate() {
        User operator = user(2, "operador", Role.OPERATOR, false);
        when(repository.findById(2L)).thenReturn(Optional.of(operator));

        UserResponse response = service().reactivate(2L);

        assertThat(operator.isActive()).isTrue();
        assertThat(response.active()).isTrue();
        verify(repository).flush();
    }
}
