package io.github.srne0.inventory;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer;
import org.springframework.context.annotation.Bean;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Hace que TODAS las peticiones de MockMvc lleguen autenticadas como administrador, sin tocar
 * cada prueba. Va por petición y no por hilo, así que también vale para las pruebas con varios
 * hilos (el contexto de seguridad no se hereda entre hilos). Una prueba que necesite otro
 * usuario, o ninguno, lo indica en su propia petición o no importa esta configuración.
 */
@TestConfiguration(proxyBeanMethods = false)
public class AuthenticatedMockMvcConfiguration {

    @Bean
    MockMvcBuilderCustomizer authenticatedAsAdmin() {
        return builder -> builder.defaultRequest(get("/").with(user("admin").roles("ADMIN")));
    }
}
