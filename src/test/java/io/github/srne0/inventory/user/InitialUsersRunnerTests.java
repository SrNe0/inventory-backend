package io.github.srne0.inventory.user;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InitialUsersRunnerTests {

    private static final String PASSWORD = "una-clave-larga-y-correcta";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private InitialUsersRunner runner(InitialUsersProperties properties) {
        return new InitialUsersRunner(properties, userRepository, passwordEncoder);
    }

    private InitialUsersRunner runner() {
        return runner(new InitialUsersProperties(null, null, null, null));
    }

    @Test
    @DisplayName("crea el usuario guardando el HASH, nunca la contraseña en claro")
    void createsWithHash() {
        when(userRepository.existsByUsernameIgnoreCase("admin")).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hash-bcrypt");

        assertThat(runner().createIfAbsent("admin", PASSWORD, Role.ADMIN)).isTrue();

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getUsername()).isEqualTo("admin");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hash-bcrypt");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    @DisplayName("si el usuario ya existe no guarda ni codifica nada")
    void doesNothingWhenItExists() {
        when(userRepository.existsByUsernameIgnoreCase("admin")).thenReturn(true);

        assertThat(runner().createIfAbsent("admin", PASSWORD, Role.ADMIN)).isFalse();

        verify(userRepository, never()).saveAndFlush(any());
        verifyNoInteractions(passwordEncoder);
    }

    @Test
    @DisplayName("si otra réplica lo crea a la vez (violación de unicidad) se trata como 'ya existía'")
    void concurrentCreationIsNotAnError() {
        when(userRepository.existsByUsernameIgnoreCase("admin")).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hash");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("uk_app_user_username_lower"));

        assertThat(runner().createIfAbsent("admin", PASSWORD, Role.ADMIN)).isFalse();
    }

    @Test
    @DisplayName("run crea administrador y operador cuando ambos están configurados")
    void runCreatesBoth() {
        InitialUsersRunner runner = runner(new InitialUsersProperties("admin", PASSWORD, "operador", PASSWORD));
        when(userRepository.existsByUsernameIgnoreCase(any())).thenReturn(false);
        when(passwordEncoder.encode(PASSWORD)).thenReturn("hash");
        when(userRepository.existsByRoleAndActiveTrue(Role.ADMIN)).thenReturn(true);

        runner.run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository, org.mockito.Mockito.times(2)).saveAndFlush(saved.capture());
        assertThat(saved.getAllValues()).extracting(User::getRole).containsExactly(Role.ADMIN, Role.OPERATOR);
    }

    @Test
    @DisplayName("sin variables no crea nada")
    void runWithoutVariablesCreatesNothing() {
        when(userRepository.existsByRoleAndActiveTrue(Role.ADMIN)).thenReturn(true);

        runner().run(null);

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("sin variables y sin administrador activo no falla: solo avisa")
    void missingAdminOnlyWarns() {
        when(userRepository.existsByRoleAndActiveTrue(Role.ADMIN)).thenReturn(false);

        runner().run(null);

        verify(userRepository, never()).saveAndFlush(any());
    }
}
