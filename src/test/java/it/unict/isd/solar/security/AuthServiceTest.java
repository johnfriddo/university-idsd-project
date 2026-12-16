package it.unict.isd.solar.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auth0.jwt.interfaces.DecodedJWT;
import it.unict.isd.solar.repository.SolarRepository;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.Environment;
import org.springframework.web.server.ResponseStatusException;

/** Passwords with scrypt, JWT tokens and the role hierarchy, without starting the server. */
class AuthServiceTest {

    private static final String SECRET = "test-only-signing-key-0123456789abcdef";

    private final SolarRepository repository = mock(SolarRepository.class);
    private final AuthService auth = service(SECRET, Clock.systemUTC());

    @Test
    void passwordsAreStoredAsSaltedScryptHashes() {
        String first = AuthService.hash("secret");
        String second = AuthService.hash("secret");

        assertThat(first).startsWith("$s0$").doesNotContain("secret").isNotEqualTo(second);
        assertThat(AuthService.matches("secret", first)).isTrue();
        assertThat(AuthService.matches("wrong", first)).isFalse();
        assertThat(AuthService.matches("secret", "not a hash")).isFalse();
    }

    @Test
    void theLoginGivesATokenWithUserRoleAndExpiry() {
        when(repository.findPasswordHash("analyst")).thenReturn(Optional.of(AuthService.hash("analyst-pass")));
        when(repository.findRole("analyst")).thenReturn(Optional.of(Role.ANALYST));

        DecodedJWT token = auth.verify(auth.login("analyst", "analyst-pass"));

        assertThat(token.getSubject()).isEqualTo("analyst");
        assertThat(AuthService.roleOf(token)).isEqualTo(Role.ANALYST);
        assertThat(token.getIssuer()).isEqualTo("solar-server");
        assertThat(Duration.between(token.getIssuedAtAsInstant(), token.getExpiresAtAsInstant()))
                .isEqualTo(Duration.ofHours(1));
    }

    @Test
    void aWrongPasswordAndAnUnknownUserGetTheSameAnswer() {
        when(repository.findPasswordHash("user")).thenReturn(Optional.of(AuthService.hash("user-pass")));
        when(repository.findPasswordHash("nobody")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> auth.login("user", "wrong")).hasMessageContaining(AuthService.INVALID_CREDENTIALS);
        assertThatThrownBy(() -> auth.login("nobody", "user-pass"))
                .hasMessageContaining(AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void aTamperedTokenIsRejected() {
        String[] parts = auth.issue("user", Role.USER).split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
                .replace("\"USER\"", "\"ADMIN\"");
        String forged = parts[0] + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + "." + parts[2];

        assertThatThrownBy(() -> auth.verify(forged)).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Invalid token");
    }

    @Test
    void anExpiredTokenOrOneSignedWithAnotherKeyIsRejected() {
        Clock twoHoursAgo = Clock.fixed(Instant.now().minus(Duration.ofHours(2)), ZoneOffset.UTC);
        String expired = service(SECRET, twoHoursAgo).issue("user", Role.USER);
        String foreign = service("another-key-of-at-least-32-bytes-0000", Clock.systemUTC()).issue("user", Role.USER);

        assertThatThrownBy(() -> auth.verify(expired)).hasMessageContaining("Token expired");
        assertThatThrownBy(() -> auth.verify(foreign)).hasMessageContaining("Invalid token");
        assertThatThrownBy(() -> auth.verify("not.a.token")).hasMessageContaining("Invalid token");
    }

    @Test
    void theSigningKeyMustBeLongEnough() {
        assertThatThrownBy(() -> service("short", Clock.systemUTC())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void eachRoleIncludesTheRolesBeforeIt() {
        assertThat(Role.ADMIN.includes(Role.ANALYST)).isTrue();
        assertThat(Role.ADMIN.includes(Role.USER)).isTrue();
        assertThat(Role.ANALYST.includes(Role.USER)).isTrue();
        assertThat(Role.ANALYST.includes(Role.ADMIN)).isFalse();
        assertThat(Role.USER.includes(Role.ANALYST)).isFalse();
    }

    private AuthService service(String secret, Clock clock) {
        return new AuthService(repository, mock(Environment.class), secret, Duration.ofHours(1), clock);
    }
}
