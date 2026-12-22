package io.github.srne0.inventory.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
public class PasswordEncoderConfig {

    /**
     * BCrypt con el coste por defecto (10 = 2^10 iteraciones): del orden de decenas de
     * milisegundos por hash, imperceptible al iniciar sesión y caro para quien intente
     * adivinar contraseñas con una base robada. El coste va dentro de cada hash, así que
     * subirlo más adelante no invalida los hashes ya guardados.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
