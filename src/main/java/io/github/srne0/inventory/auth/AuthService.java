package io.github.srne0.inventory.auth;

import io.github.srne0.inventory.auth.dto.LoginRequest;
import io.github.srne0.inventory.auth.dto.TokenResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private static final String ROLE_PREFIX = "ROLE_";

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthService(AuthenticationManager authenticationManager, JwtService jwtService) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    /**
     * Cualquier fallo (usuario inexistente, contraseña incorrecta o usuario inactivo) lanza una
     * AuthenticationException; el advice responde siempre lo mismo para no revelar cuál fue.
     */
    public TokenResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.username().trim(), request.password()));

        String role = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(authority -> authority.startsWith(ROLE_PREFIX))
                .map(authority -> authority.substring(ROLE_PREFIX.length()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("El usuario autenticado no tiene rol"));

        // getName() devuelve el nombre canónico guardado, aunque se haya escrito con otras mayúsculas.
        JwtService.AccessToken token = jwtService.issue(authentication.getName(), role);
        return TokenResponse.bearer(token.value(), token.expiresInSeconds());
    }
}
