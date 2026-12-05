package it.unict.isd.solar.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import com.auth0.jwt.interfaces.DecodedJWT;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Creates and verifies the JSON Web Tokens (slide L5_Token) with the auth0 library.
 *
 * <p>A token carries the standard claims {@code iss}, {@code sub}, {@code iat}, {@code exp}, {@code jti} and the
 * active {@code role}, signed with HMAC-SHA256. Since the signature covers all of them, the client cannot change
 * its role or extend the expiry without the server noticing. The token is the whole session state and is kept
 * by the client (Client Session State, slide L6), so the server needs no token store: verifying the signature
 * is enough.
 */
@Component
public class TokenService {

    static final String ROLE_CLAIM = "role";
    static final int MIN_SECRET_BYTES = 32;

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    private final Algorithm algorithm;
    private final JWTVerifier verifier;
    private final String issuer;
    private final Duration validity;
    private final Clock clock;

    @Autowired
    public TokenService(SecurityProperties properties) {
        this(properties, Clock.systemUTC());
    }

    /** With a given clock, so that tests can issue tokens in the past. */
    TokenService(SecurityProperties properties, Clock clock) {
        this.algorithm = Algorithm.HMAC256(signingKey(properties.jwtSecret()));
        this.issuer = properties.issuer();
        this.validity = properties.tokenValidity();
        this.clock = clock;
        this.verifier = ((JWTVerifier.BaseVerification) JWT.require(algorithm).withIssuer(issuer)).build(clock);
    }

    /** Creates the signed token of a user who has just authenticated. */
    public IssuedToken issue(String username, Role role) {
        Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(validity);
        String tokenId = UUID.randomUUID().toString();
        String token = JWT.create()
                .withIssuer(issuer)
                .withSubject(username)
                .withIssuedAt(issuedAt)
                .withExpiresAt(expiresAt)
                .withJWTId(tokenId)
                .withClaim(ROLE_CLAIM, role.name())
                .sign(algorithm);
        return new IssuedToken(token, new Session(username, role, tokenId, expiresAt));
    }

    /**
     * Checks signature, issuer and expiry of a token and returns the session it carries.
     *
     * @throws AuthenticationException if the token is malformed, tampered with, expired or incomplete
     */
    public Session verify(String token) {
        try {
            DecodedJWT jwt = verifier.verify(token);
            String role = jwt.getClaim(ROLE_CLAIM).asString();
            if (jwt.getSubject() == null || jwt.getId() == null || jwt.getExpiresAt() == null || role == null) {
                throw new AuthenticationException("Invalid token: missing claims");
            }
            return new Session(jwt.getSubject(), Role.valueOf(role), jwt.getId(), jwt.getExpiresAtAsInstant());
        } catch (TokenExpiredException e) {
            throw new AuthenticationException("Token expired", e);
        } catch (JWTVerificationException | IllegalArgumentException e) {
            throw new AuthenticationException("Invalid token", e);
        }
    }

    private static byte[] signingKey(String secret) {
        if (secret == null || secret.isBlank()) {
            log.warn("SOLAR_JWT_SECRET is not set: using a random signing key, so tokens are lost at restart");
            byte[] key = new byte[MIN_SECRET_BYTES];
            new SecureRandom().nextBytes(key);
            return key;
        }
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "The JWT signing key must be at least " + MIN_SECRET_BYTES + " bytes long (HMAC-SHA256)");
        }
        return key;
    }
}
