package it.unict.isd.solar.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void storesAnScryptHashWithTheParametersOfTheSlides() {
        String hash = hasher.hash("secret");

        // format of SCryptUtil: $s0$<parameters>$<salt>$<derived key>, where the parameters are written in hex as
        // log2(N) | r | p: f0801 means N = 2^15 = 32768, r = 8, p = 1
        assertThat(hash).startsWith("$s0$f0801$").doesNotContain("secret");
    }

    @Test
    void recognisesTheRightPasswordOnly() {
        String hash = hasher.hash("secret");

        assertThat(hasher.matches("secret", hash)).isTrue();
        assertThat(hasher.matches("Secret", hash)).isFalse();
        assertThat(hasher.matches("", hash)).isFalse();
    }

    @Test
    void theSaltMakesTwoHashesOfTheSamePasswordDifferent() {
        String first = hasher.hash("secret");
        String second = hasher.hash("secret");

        assertThat(first).isNotEqualTo(second);
        assertThat(hasher.matches("secret", first)).isTrue();
        assertThat(hasher.matches("secret", second)).isTrue();
    }

    @Test
    void rejectsAMalformedStoredHash() {
        assertThat(hasher.matches("secret", "not-a-hash")).isFalse();
    }
}
