package io.github.srne0.inventory.auth;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Service
public class JwtService {

    public record AccessToken(String value, long expiresInSeconds) {
    }

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final Clock clock;

    public JwtService(JwtEncoder encoder, JwtProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Emite un token firmado con HS256. Lleva solo lo necesario para autorizar: quién es (sub),
     * su rol y la vigencia. El token va firmado, NO cifrado: cualquiera puede leer su contenido,
     * así que nunca incluye hashes, correos ni datos sensibles.
     */
    public AccessToken issue(String username, String role) {
        // Los claims de fecha son segundos; sin truncar, iat y exp tendrían decimales.
        Instant issuedAt = Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
        Duration validity = Duration.ofMinutes(properties.expirationMinutes());

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(username)
                .issuedAt(issuedAt)
                .expiresAt(issuedAt.plus(validity))
                .claim("role", role)
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();

        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(token, validity.toSeconds());
    }
}
