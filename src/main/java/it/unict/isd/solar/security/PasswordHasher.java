package it.unict.isd.solar.security;

import com.lambdaworks.crypto.SCryptUtil;
import org.springframework.stereotype.Component;

/**
 * Password hashing with scrypt and a random salt (slide L5_Auth-hash).
 *
 * <p>scrypt is deliberately slow and memory hungry, so that trying a dictionary of passwords against a stolen
 * hash takes years. The salt makes the hash different even for two users with the same password, which defeats
 * precomputed rainbow tables. {@link SCryptUtil} stores the salt and the parameters inside the hash, so
 * {@link #matches} can reuse them.
 */
@Component
public class PasswordHasher {

    /** Work factor N, a power of 2: memory and CPU grow linearly with it (128 · N · r bytes, here 32 MiB). */
    static final int N = 32768;
    /** Block size r. */
    static final int R = 8;
    /** Parallelism p. */
    static final int P = 1;

    /** Hashes a password with a new random salt; the parameters are those of the slides. */
    public String hash(String password) {
        return SCryptUtil.scrypt(password, N, R, P);
    }

    /** Whether the password produces the stored hash, using the salt and parameters stored in it. */
    public boolean matches(String password, String storedHash) {
        try {
            return SCryptUtil.check(password, storedHash);
        } catch (IllegalArgumentException malformedHash) {
            return false;
        }
    }
}
