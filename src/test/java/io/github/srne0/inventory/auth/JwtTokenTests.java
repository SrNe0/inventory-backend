package io.github.srne0.inventory.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Emisión y validación del token sin arrancar Spring. La clave mide 64 bytes a propósito: así
 * sería válida también para HS384 y HS512, y se puede comprobar que el servidor, aun
 * pudiendo verificar esas firmas, solo acepta HS256.
 */
class JwtTokenTests {

    private static final byte[] KEY = "k".repeat(64).getBytes(StandardCharsets.UTF_8);
    private static final String ISSUER = "inventory-api";

    private final JwtProperties properties = new JwtProperties(Base64.getEncoder().encodeToString(KEY), 60, ISSUER);
    private final JwtConfig config = new JwtConfig();
    private final JwtEncoder encoder = config.jwtEncoder(properties);
    private final JwtDecoder decoder = config.jwtDecoder(properties);

    private String issueAt(Clock clock, String role) {
        return new JwtService(encoder, properties, clock).issue("Diego", role).value();
    }

    private String issueNow(String role) {
        return issueAt(Clock.systemUTC(), role);
    }

    private static String sign(MacAlgorithm algorithm, byte[] key, String issuer, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(issuer).subject("Diego")
                .issuedAt(Instant.now().truncatedTo(ChronoUnit.SECONDS)).expiresAt(expiresAt).claim("role", "ADMIN").build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
                .encode(JwtEncoderParameters.from(JwsHeader.with(algorithm).build(), claims)).getTokenValue();
    }

    private static Instant inOneHour() {
        return Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS);
    }

    @Test
    @DisplayName("el token lleva sub, role, iss, iat y exp, y expiresIn coincide con la vigencia")
    void issuedTokenHasTheExpectedClaims() {
        JwtService.AccessToken token = new JwtService(encoder, properties, Clock.systemUTC()).issue("Diego", "ADMIN");

        Jwt jwt = decoder.decode(token.value());

        assertThat(jwt.getSubject()).isEqualTo("Diego");
        assertThat(jwt.<String>getClaim("role")).isEqualTo("ADMIN");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(60));
        assertThat(token.expiresInSeconds()).isEqualTo(3600);
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    @DisplayName("el token no lleva más datos que los necesarios")
    void tokenCarriesNothingElse() {
        Jwt jwt = decoder.decode(issueNow("OPERATOR"));

        assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("iss", "sub", "iat", "exp", "role");
    }

    @Test
    @DisplayName("iat y exp son segundos enteros, sin fracciones")
    void datesAreWholeSeconds() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-22T12:00:00.987654Z"), java.time.ZoneOffset.UTC);

        String token = new JwtService(encoder, properties, clock).issue("Diego", "ADMIN").value();
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);

        // 2026-12-22T12:00:00Z = 1797940800 s; los 987 ms se descartan. exp = iat + 3600.
        // (El orden de los campos del JSON no está garantizado, por eso no se asume.)
        assertThat(payload)
                .containsPattern("\"iat\":1797940800[,}]")
                .containsPattern("\"exp\":1797944400[,}]");
    }

    @Test
    @DisplayName("un token caducado hace más del margen de 5 s se rechaza")
    void expiredTokenIsRejected() {
        Clock twoHoursAgo = Clock.offset(Clock.systemUTC(), Duration.ofHours(-2));

        assertThatThrownBy(() -> decoder.decode(issueAt(twoHoursAgo, "ADMIN"))).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("el margen de reloj es de 5 s, no los 60 s por defecto de Spring")
    void clockSkewIsFiveSeconds() {
        // Caduca hace 2 s: dentro del margen.
        Clock expiredTwoSecondsAgo = Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-60).minusSeconds(2));
        assertThat(decoder.decode(issueAt(expiredTwoSecondsAgo, "ADMIN")).getSubject()).isEqualTo("Diego");

        // Caduca hace 10 s: fuera del margen (con los 60 s por defecto aún se aceptaría).
        Clock expiredTenSecondsAgo = Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-60).minusSeconds(10));
        assertThatThrownBy(() -> decoder.decode(issueAt(expiredTenSecondsAgo, "ADMIN"))).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("un token con el payload alterado se rechaza (la firma ya no coincide)")
    void tamperedPayloadIsRejected() {
        String[] parts = issueNow("OPERATOR").split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(
                payload.replace("\"role\":\"OPERATOR\"", "\"role\":\"ADMIN\"").getBytes(StandardCharsets.UTF_8));
        assertThat(forged).isNotEqualTo(parts[1]);

        assertThatThrownBy(() -> decoder.decode(parts[0] + "." + forged + "." + parts[2]))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("un token firmado con otra clave se rechaza")
    void tokenSignedWithAnotherKeyIsRejected() {
        byte[] otherKey = "x".repeat(64).getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> decoder.decode(sign(MacAlgorithm.HS256, otherKey, ISSUER, inOneHour())))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("un token de otro emisor se rechaza aunque la firma sea correcta")
    void tokenFromAnotherIssuerIsRejected() {
        assertThatThrownBy(() -> decoder.decode(sign(MacAlgorithm.HS256, KEY, "otro-sistema", inOneHour())))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("el servidor fija HS256: un token HS384 o HS512 firmado con la misma clave se rechaza")
    void otherHmacAlgorithmsAreRejected() {
        assertThat(decoder.decode(sign(MacAlgorithm.HS256, KEY, ISSUER, inOneHour())).getSubject()).isEqualTo("Diego");

        assertThatThrownBy(() -> decoder.decode(sign(MacAlgorithm.HS384, KEY, ISSUER, inOneHour())))
                .isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(sign(MacAlgorithm.HS512, KEY, ISSUER, inOneHour())))
                .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("un token con alg none (sin firma) se rechaza")
    void algNoneIsRejected() {
        var encoderB64 = Base64.getUrlEncoder().withoutPadding();
        String header = encoderB64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = encoderB64.encodeToString(("{\"iss\":\"" + ISSUER + "\",\"sub\":\"Diego\",\"role\":\"ADMIN\","
                + "\"exp\":" + inOneHour().getEpochSecond() + "}").getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> decoder.decode(header + "." + payload + ".")).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(header + "." + payload)).isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("un texto que no es un JWT se rechaza")
    void garbageIsRejected() {
        assertThatThrownBy(() -> decoder.decode("esto-no-es-un-token")).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode("a.b.c")).isInstanceOf(JwtException.class);
    }
}
