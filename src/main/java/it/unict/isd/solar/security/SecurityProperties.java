package it.unict.isd.solar.security;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings under {@code solar.security} in application.properties.
 *
 * @param issuer        the {@code iss} claim of the tokens
 * @param jwtSecret     key that signs the tokens, at least 32 characters, from the {@code SOLAR_JWT_SECRET}
 *                      environment variable; if blank, a random key is generated at each start
 * @param tokenValidity how long a token stays valid
 * @param demoUsers     accounts created at startup when there are no users
 */
@ConfigurationProperties("solar.security")
public record SecurityProperties(
        @DefaultValue("solar-server") String issuer,
        String jwtSecret,
        @DefaultValue("1h") Duration tokenValidity,
        @DefaultValue List<DemoUser> demoUsers) {

    public record DemoUser(String username, String password, Role role) {

        @Override
        public String toString() {
            return "DemoUser[username=" + username + ", role=" + role + "]";
        }
    }
}
