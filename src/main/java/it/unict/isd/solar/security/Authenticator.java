package it.unict.isd.solar.security;

import it.unict.isd.solar.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authenticator pattern (slide L5_Auth-hash): the single point where a subject proves who it is.
 *
 * <p>It checks the password against the stored AuthenticationInfo (the scrypt hash of {@link User}) and, if it
 * matches, creates the ProofOfIdentity: a signed token, so the client does not have to send the password again
 * at each request.
 */
@Service
public class Authenticator {

    static final String INVALID_CREDENTIALS = "Invalid username or password";

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final TokenService tokens;
    private final String unknownUserHash;

    public Authenticator(UserRepository users, PasswordHasher hasher, TokenService tokens) {
        this.users = users;
        this.hasher = hasher;
        this.tokens = tokens;
        this.unknownUserHash = hasher.hash(UUID.randomUUID().toString());
    }

    /**
     * Verifies the credentials and returns the token of the user.
     *
     * <p>An unknown username is checked against a dummy hash, so it takes as long as a wrong password and the
     * answer is the same: the response does not reveal which usernames exist.
     *
     * @throws AuthenticationException if the username does not exist or the password is wrong
     */
    @Transactional(readOnly = true)
    public IssuedToken login(String username, String password) {
        Optional<User> user = users.findByUsername(username);
        boolean passwordMatches = hasher.matches(password, user.map(User::getPasswordHash).orElse(unknownUserHash));
        if (user.isEmpty() || !passwordMatches) {
            throw new AuthenticationException(INVALID_CREDENTIALS);
        }
        return tokens.issue(user.get().getUsername(), user.get().getRole());
    }
}
