package io.github.srne0.inventory.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;

/**
 * Orígenes del navegador que pueden llamar a la API (CORS), por entorno.
 *
 * Sin valor, no se permite ninguno (lo más seguro). Se valida al arrancar: un origen mal
 * escrito no daría error en ningún sitio, simplemente el frontend dejaría de funcionar sin
 * explicación, y un comodín abriría la API a cualquier sitio web.
 *
 * @param allowedOrigins orígenes exactos, p. ej. https://app.ejemplo.com (sin barra final ni ruta)
 */
@ConfigurationProperties("inventory.security.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        List<String> origins = allowedOrigins == null ? List.<String>of() : allowedOrigins.stream()
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        origins.forEach(CorsProperties::validate);
        allowedOrigins = origins;
    }

    private static void validate(String origin) {
        if (origin.contains("*")) {
            throw new IllegalArgumentException("CORS_ALLOWED_ORIGINS no admite comodines (\"" + origin
                    + "\"): lista los orígenes exactos, por ejemplo https://app.ejemplo.com");
        }
        URI uri;
        try {
            uri = new URI(origin);
        } catch (URISyntaxException e) {
            throw new IllegalArgumentException("CORS_ALLOWED_ORIGINS contiene un origen mal formado: \"" + origin + "\"");
        }
        boolean httpScheme = "http".equals(uri.getScheme()) || "https".equals(uri.getScheme());
        if (!httpScheme || uri.getHost() == null) {
            throw new IllegalArgumentException("CORS_ALLOWED_ORIGINS: \"" + origin
                    + "\" debe empezar por http:// o https:// e incluir el servidor");
        }
        // El navegador envía el origen sin ruta ni barra final: con ellas nunca coincidiría.
        boolean hasPathOrExtras = (uri.getPath() != null && !uri.getPath().isEmpty())
                || uri.getQuery() != null || uri.getFragment() != null || uri.getUserInfo() != null;
        if (hasPathOrExtras) {
            throw new IllegalArgumentException("CORS_ALLOWED_ORIGINS: \"" + origin
                    + "\" debe ser solo esquema, servidor y puerto (sin barra final, ruta ni parámetros)");
        }
    }
}
