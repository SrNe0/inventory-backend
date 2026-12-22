package io.github.srne0.inventory.user;

import io.github.srne0.inventory.TestcontainersConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// replace = NONE: sin esto, @DataJpaTest sustituiría el datasource por una H2 en memoria.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class UserRepositoryTests {

    private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ012345";

    @Autowired
    private UserRepository repository;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("guardar asigna id, activo y fechas, y conserva el rol")
    void saveAssignsDefaults() {
        User saved = repository.saveAndFlush(new User("diego", HASH, Role.ADMIN));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getCreatedAt()).isNotNull().isEqualTo(saved.getUpdatedAt());
        assertThat(repository.findById(saved.getId()))
                .hasValueSatisfying(u -> assertThat(u.getRole()).isEqualTo(Role.ADMIN));
    }

    @Test
    @DisplayName("el rol se guarda como texto, no como número")
    void roleIsStoredAsText() {
        User saved = repository.saveAndFlush(new User("operador", HASH, Role.OPERATOR));

        String stored = jdbc.queryForObject("SELECT role FROM app_user WHERE id = ?", String.class, saved.getId());
        assertThat(stored).isEqualTo("OPERATOR");
    }

    @Test
    @DisplayName("el nombre de usuario es único sin distinguir mayúsculas")
    void usernameIsUniqueIgnoringCase() {
        repository.saveAndFlush(new User("Admin", HASH, Role.ADMIN));

        assertThatThrownBy(() -> repository.saveAndFlush(new User("admin", HASH, Role.OPERATOR)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("uk_app_user_username_lower");
    }

    @Test
    @DisplayName("findByUsernameIgnoreCase encuentra el usuario sin importar las mayúsculas")
    void findsIgnoringCase() {
        repository.saveAndFlush(new User("Admin", HASH, Role.ADMIN));

        assertThat(repository.findByUsernameIgnoreCase("ADMIN")).isPresent();
        assertThat(repository.findByUsernameIgnoreCase("admin").orElseThrow().getUsername()).isEqualTo("Admin");
        assertThat(repository.existsByUsernameIgnoreCase("aDmIn")).isTrue();
        assertThat(repository.findByUsernameIgnoreCase("otro")).isEmpty();
    }

    @Test
    @DisplayName("la base rechaza un rol inventado aunque se escriba SQL a mano")
    void checkConstraintRejectsUnknownRole() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO app_user (username, password_hash, role) VALUES ('intruso', ?, 'SUPERADMIN')", HASH))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_app_user_role");
    }

    @Test
    @DisplayName("el toString no incluye el hash de la contraseña")
    void toStringDoesNotLeakTheHash() {
        User saved = repository.saveAndFlush(new User("diego", HASH, Role.ADMIN));

        assertThat(saved.toString())
                .contains("diego", "ADMIN")
                .doesNotContain(HASH)
                .doesNotContain("$2a$");
    }

    @Test
    @DisplayName("actualizar cambia updatedAt y conserva createdAt")
    void updateKeepsCreatedAt() {
        User saved = repository.saveAndFlush(new User("diego", HASH, Role.OPERATOR));
        var created = saved.getCreatedAt();

        saved.setActive(false);
        repository.saveAndFlush(saved);

        assertThat(saved.getCreatedAt()).isEqualTo(created);
        assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(created);
        assertThat(repository.findById(saved.getId()).orElseThrow().isActive()).isFalse();
    }
}
