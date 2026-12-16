package it.unict.isd.solar.security;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.exceptions.TokenExpiredException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.lambdaworks.crypto.SCryptUtil;
import it.unict.isd.solar.repository.SolarRepository;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/**
 * Authentication: passwords, tokens and the session of the current request.
 *
 * <ul>
 *   <li><b>Passwords with scrypt and salt (slide L5_Auth-hash).</b> Only the hash is stored. scrypt is slow and
 *       memory hungry on purpose, so trying a dictionary against a stolen hash takes years; the random salt makes
 *       two equal passwords give different hashes. The salt and the parameters are stored inside the hash.</li>
 *   <li><b>Token (slide L5_Token).</b> After the login the client receives a JWT signed with HMAC-SHA256 that
 *       carries the user ({@code sub}), the role, the issue time and the expiry. The signature covers them all, so
 *       the client cannot change its role or extend the expiry.</li>
 *   <li><b>Client Session State (slide L6).</b> The token is the whole session and the client keeps it: the server
 *       stores nothing between two requests and only checks the signature of the token each request carries in
 *       {@code Authorization: Bearer <token>}.</li>
 * </ul>
 */
@Service
public class AuthService {

    static final String ROLE_CLAIM = "role";
    static final String ISSUER = "solar-server";
    static final int MIN_SECRET_BYTES = 32;
    static final String INVALID_CREDENTIALS = "Invalid username or password";

    /** scrypt parameters of the slides: N = 2^15, r = 8, p = 1 (32 MiB of memory per hash). */
    private static final int SCRYPT_N = 32768;
    private static final int SCRYPT_R = 8;
    private static final int SCRYPT_P = 1;
    private static final String BEARER = "Bearer ";

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final SolarRepository repository;
    private final Environment environment;
    private final Algorithm algorithm;
    private final JWTVerifier verifier;
    private final Duration validity;
    private final Clock clock;
    /** Checked for unknown usernames, so they take as long as a wrong password and are not revealed. */
    private final String unknownUserHash;

    @Autowired
    public AuthService(SolarRepository repository, Environment environment,
            @Value("${solar.security.jwt-secret:}") String secret,
            @Value("${solar.security.token-validity:1h}") Duration validity) {
        this(repository, environment, secret, validity, Clock.systemUTC());
    }

    /** With a given clock, so that tests can issue tokens in the past. */
    AuthService(SolarRepository repository, Environment environment, String secret, Duration validity, Clock clock) {
        this.repository = repository;
        this.environment = environment;
        this.algorithm = Algorithm.HMAC256(signingKey(secret));
        this.validity = validity;
        this.clock = clock;
        this.verifier = ((JWTVerifier.BaseVerification) JWT.require(algorithm).withIssuer(ISSUER)).build(clock);
        this.unknownUserHash = hash(UUID.randomUUID().toString());
    }

    /**
     * Checks the credentials and returns a signed token for the user.
     *
     * @throws ResponseStatusException 401 if the username does not exist or the password is wrong
     */
    public String login(String username, String password) {
        Optional<String> storedHash = repository.findPasswordHash(username);
        boolean matches = matches(password, storedHash.orElse(unknownUserHash));
        if (storedHash.isEmpty() || !matches) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, INVALID_CREDENTIALS);
        }
        return issue(username, repository.findRole(username).orElseThrow());
    }

    /** Creates the signed token of a user. */
    String issue(String username, Role role) {
        Instant issuedAt = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        return JWT.create()
                .withIssuer(ISSUER)
                .withSubject(username)
                .withIssuedAt(issuedAt)
                .withExpiresAt(issuedAt.plus(validity))
                .withJWTId(UUID.randomUUID().toString())
                .withClaim(ROLE_CLAIM, role.name())
                .sign(algorithm);
    }

    /**
     * Checks signature, issuer, expiry and claims of a token.
     *
     * @throws ResponseStatusException 401 if the token is malformed, tampered with, expired or incomplete
     */
    public DecodedJWT verify(String token) {
        try {
            DecodedJWT jwt = verifier.verify(token);
            if (jwt.getSubject() == null || jwt.getExpiresAt() == null) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token: missing claims");
            }
            roleOf(jwt);
            return jwt;
        } catch (TokenExpiredException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token expired", e);
        } catch (JWTVerificationException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token", e);
        }
    }

    /**
     * The session of the current HTTP request: the verified token in its {@code Authorization} header.
     *
     * @throws ResponseStatusException 401 if there is no request, no bearer token, or the token is not valid
     */
    public DecodedJWT currentSession() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "No request to authenticate");
        }
        String header = attributes.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Missing bearer token");
        }
        return verify(header.substring(BEARER.length()).trim());
    }

    /** The role carried by a token. */
    public static Role roleOf(DecodedJWT jwt) {
        String role = jwt.getClaim(ROLE_CLAIM).asString();
        try {
            return Role.valueOf(role);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid token: unknown role", e);
        }
    }

    /**
     * Creates the demo accounts {@code user}, {@code analyst} and {@code admin}, one per role, when there are no
     * users; their passwords come from {@code solar.security.demo-password.*}. Registration is not among the
     * requirements, so the accounts are predefined.
     */
    public void createDemoUsers() {
        if (repository.countUsers() > 0) {
            return;
        }
        for (Role role : Role.values()) {
            String username = role.name().toLowerCase(Locale.ROOT);
            String password = environment.getRequiredProperty("solar.security.demo-password." + username);
            repository.insertUser(username, hash(password), role);
            log.info("Created demo user '{}' with role {}", username, role);
        }
    }

    /** Hashes a password with a new random salt. */
    static String hash(String password) {
        return SCryptUtil.scrypt(password, SCRYPT_N, SCRYPT_R, SCRYPT_P);
    }

    /** Whether the password gives the stored hash, using the salt and the parameters stored in it. */
    static boolean matches(String password, String storedHash) {
        try {
            return SCryptUtil.check(password, storedHash);
        } catch (IllegalArgumentException malformedHash) {
            return false;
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
