package io.github.srne0.inventory.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Crea al arrancar los usuarios iniciales definidos por variables de entorno. Estrictamente
 * "crear si no existe": un usuario existente no se toca (ni contraseña, ni rol, ni estado).
 * No es transaccional a propósito: cada guardado tiene su propia transacción, así un choque de
 * unicidad con otra réplica no deja marcada para deshacer una transacción mayor.
 */
@Component
@EnableConfigurationProperties(InitialUsersProperties.class)
public class InitialUsersRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialUsersRunner.class);

    private final InitialUsersProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public InitialUsersRunner(InitialUsersProperties properties, UserRepository userRepository,
                              PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (properties.hasAdmin()) {
            createIfAbsent(properties.adminUsername(), properties.adminPassword(), Role.ADMIN);
        }
        if (properties.hasOperator()) {
            createIfAbsent(properties.operatorUsername(), properties.operatorPassword(), Role.OPERATOR);
        }
        if (!userRepository.existsByRoleAndActiveTrue(Role.ADMIN)) {
            log.warn("No hay ningún administrador activo y no se definió INITIAL_ADMIN_USERNAME / "
                    + "INITIAL_ADMIN_PASSWORD: nadie podrá iniciar sesión como ADMIN hasta que exista uno.");
        }
    }

    /**
     * @return true si creó el usuario; false si ya existía (o lo creó otra réplica a la vez).
     */
    boolean createIfAbsent(String username, String rawPassword, Role role) {
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            log.info("Usuario inicial '{}' ya existía; no se modifica", username);
            return false;
        }
        String passwordHash = passwordEncoder.encode(rawPassword);
        try {
            userRepository.saveAndFlush(new User(username, passwordHash, role));
            log.info("Usuario inicial '{}' creado con rol {}", username, role);
            return true;
        } catch (DataIntegrityViolationException ex) {
            log.info("Usuario inicial '{}' ya existía (creado concurrentemente); no se modifica", username);
            return false;
        }
    }
}
