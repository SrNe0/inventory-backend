package io.github.srne0.inventory.user;

import io.github.srne0.inventory.common.pagination.Pageables;
import io.github.srne0.inventory.user.dto.UserCreateRequest;
import io.github.srne0.inventory.user.dto.UserResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Gestión de usuarios.
 */
@Service
@Transactional
public class UserService {

    private final UserRepository repository;
    private final PasswordEncoder passwordEncoder;
    private final UserSortValidator sortValidator;

    public UserService(UserRepository repository, PasswordEncoder passwordEncoder,
                       UserSortValidator sortValidator) {
        this.repository = repository;
        this.passwordEncoder = passwordEncoder;
        this.sortValidator = sortValidator;
    }

    public UserResponse create(UserCreateRequest request) {
        String username = request.username().trim();
        if (repository.existsByUsernameIgnoreCase(username)) {
            throw new DuplicateUsernameException(username);
        }
        // Se guarda solo el hash. Si dos altas con el mismo nombre pasan la comprobación a la vez,
        // el índice único sobre lower(username) rechaza la segunda y el advice lo traduce a 409.
        User user = new User(username, passwordEncoder.encode(request.password()), request.role());
        return UserResponse.from(repository.save(user));
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> list(Pageable pageable) {
        sortValidator.validate(pageable);
        return repository.findAll(Pageables.withIdTiebreaker(pageable)).map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return UserResponse.from(find(id));
    }

    public UserResponse reactivate(Long id) {
        User user = find(id);
        if (!user.isActive()) {
            user.setActive(true);
            repository.flush();
        }
        return UserResponse.from(user);
    }

    private User find(Long id) {
        return repository.findById(id).orElseThrow(() -> new UserNotFoundException(id));
    }

    /**
     * Baja lógica e idempotente de un usuario, impidiendo dejar el sistema sin ningún
     * administrador activo (incluso ante desactivaciones concurrentes / write skew).
     */
    public void deactivate(Long id) {
        User user = find(id);
        if (user.getRole() != Role.ADMIN) {
            if (user.isActive()) {
                user.setActive(false);
            }
            return;
        }

        List<User> activeAdmins = repository.findActiveByRoleForUpdate(Role.ADMIN);
        User lockedAdmin = activeAdmins.stream()
                .filter(admin -> admin.getId().equals(id))
                .findFirst()
                .orElse(null);
        if (lockedAdmin == null) {
            return;
        }
        if (activeAdmins.size() <= 1) {
            throw new LastAdminException();
        }
        lockedAdmin.setActive(false);
    }
}
