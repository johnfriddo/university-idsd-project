package it.unict.isd.solar.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class TokenServiceTest {

    private static final String SECRET = "unit-test-signing-key-0123456789abcdef";
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final TokenService tokens = service(SECRET, NOW);

    @Test
    void writesTheStandardClaimsAndTheRole() {
        IssuedToken issued = tokens.issue("analyst", Role.ANALYST);

        DecodedJWT jwt = JWT.decode(issued.token());
        assertThat(jwt.getIssuer()).isEqualTo("solar-server");
        assertThat(jwt.getSubject()).isEqualTo("analyst");
        assertThat(jwt.getIssuedAtAsInstant()).isEqualTo(NOW);
        assertThat(jwt.getExpiresAtAsInstant()).isEqualTo(NOW.plus(Duration.ofHours(1)));
        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getClaim("role").asString()).isEqualTo("ANALYST");
        assertThat(jwt.getAlgorithm()).isEqualTo("HS256");
    }

    @Test
    void readsBackTheSessionFromAValidToken() {
        IssuedToken issued = tokens.issue("admin", Role.ADMIN);

        Session session = tokens.verify(issued.token());

        assertThat(session).isEqualTo(issued.session());
        assertThat(session.role()).isEqualTo(Role.ADMIN);
        assertThat(session.expiresAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
    }

    @Test
    void givesEachTokenItsOwnId() {
        assertThat(tokens.issue("user", Role.USER).session().tokenId())
                .isNotEqualTo(tokens.issue("user", Role.USER).session().tokenId());
    }

    @Test
    void rejectsAnExpiredToken() {
        String token = tokens.issue("user", Role.USER).token();
        TokenService twoHoursLater = service(SECRET, NOW.plus(Duration.ofHours(2)));

        assertThatThrownBy(() -> twoHoursLater.verify(token))
                .isInstanceOf(AuthenticationException.class)
                .hasMessage("Token expired");
    }

    @Test
    void rejectsATokenWhoseRoleWasChanged() {
        String token = tokens.issue("user", Role.USER).token();
        String[] parts = token.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forged = payload.replace("\"role\":\"USER\"", "\"role\":\"ADMIN\"");
        assertThat(forged).isNotEqualTo(payload);
        String tampered = parts[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString(forged.getBytes(StandardCharsets.UTF_8))
                + "." + parts[2];

        assertThatThrownBy(() -> tokens.verify(tampered))
                .isInstanceOf(AuthenticationException.class)
                .hasMessage("Invalid token");
    }

    @Test
    void rejectsATokenSignedWithAnotherKey() {
        String foreign = service("another-signing-key-0123456789abcdefgh", NOW).issue("admin", Role.ADMIN).token();

        assertThatThrownBy(() -> tokens.verify(foreign)).isInstanceOf(AuthenticationException.class);
    }

    @Test
    void rejectsATokenOfAnotherIssuer() {
        String token = JWT.create().withIssuer("someone-else").withSubject("admin").withJWTId("x")
                .withExpiresAt(NOW.plusSeconds(60)).withClaim("role", "ADMIN")
                .sign(Algorithm.HMAC256(SECRET));

        assertThatThrownBy(() -> tokens.verify(token)).isInstanceOf(AuthenticationException.class);
    }

    @Test
    void rejectsATokenWithoutRoleOrWithAnUnknownRole() {
        String withoutRole = JWT.create().withIssuer("solar-server").withSubject("admin").withJWTId("x")
                .withExpiresAt(NOW.plusSeconds(60)).sign(Algorithm.HMAC256(SECRET));
        String unknownRole = JWT.create().withIssuer("solar-server").withSubject("admin").withJWTId("x")
                .withExpiresAt(NOW.plusSeconds(60)).withClaim("role", "ROOT").sign(Algorithm.HMAC256(SECRET));

        assertThatThrownBy(() -> tokens.verify(withoutRole)).isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> tokens.verify(unknownRole)).isInstanceOf(AuthenticationException.class);
    }

    @Test
    void rejectsTextThatIsNotAToken() {
        assertThatThrownBy(() -> tokens.verify("hello")).isInstanceOf(AuthenticationException.class);
        assertThatThrownBy(() -> tokens.verify("")).isInstanceOf(AuthenticationException.class);
    }

    @Test
    void refusesAKeyTooShortForHmacSha256() {
        assertThatThrownBy(() -> service("short", NOW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void withoutAConfiguredKeyUsesARandomOneForEachServer() {
        TokenService first = service("", NOW);
        TokenService second = service(null, NOW);
        String token = first.issue("user", Role.USER).token();

        assertThat(first.verify(token).username()).isEqualTo("user");
        assertThatThrownBy(() -> second.verify(token)).isInstanceOf(AuthenticationException.class);
    }

    private static TokenService service(String secret, Instant now) {
        SecurityProperties properties = new SecurityProperties("solar-server", secret, Duration.ofHours(1), List.of());
        return new TokenService(properties, Clock.fixed(now, ZoneOffset.UTC));
    }
}
