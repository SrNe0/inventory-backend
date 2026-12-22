package io.github.srne0.inventory.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
class AuthenticationConfig {

    /**
     * Comprueba usuario y contraseña. DaoAuthenticationProvider ya compara contra un hash falso
     * cuando el usuario no existe, para que no se pueda saber por el tiempo de respuesta qué
     * nombres están registrados.
     */
    @Bean
    AuthenticationManager authenticationManager(UserDetailsService userDetailsService,
                                                PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        // Por defecto "usuario inactivo" se comprueba ANTES de verificar la contraseña: saltaría
        // el trabajo de BCrypt y el tiempo de respuesta delataría las cuentas dadas de baja.
        // Aquí se comprueba después, con el mismo coste que cualquier otro intento fallido.
        provider.setPreAuthenticationChecks(details -> { });
        provider.setPostAuthenticationChecks(details -> {
            if (!details.isEnabled()) {
                throw new DisabledException("Usuario inactivo");
            }
        });
        return new ProviderManager(provider);
    }
}
