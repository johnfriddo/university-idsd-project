package it.unict.isd.solar.security;

import it.unict.isd.solar.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the demo accounts listed in {@code solar.security.demo-users}, one per role, when there are no users.
 * Registration is not among the requirements, so accounts are predefined.
 */
@Component
public class DemoUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

    private final UserRepository users;
    private final PasswordHasher hasher;
    private final SecurityProperties properties;

    public DemoUserSeeder(UserRepository users, PasswordHasher hasher, SecurityProperties properties) {
        this.users = users;
        this.hasher = hasher;
        this.properties = properties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        for (SecurityProperties.DemoUser demo : properties.demoUsers()) {
            users.save(new User(demo.username(), hasher.hash(demo.password()), demo.role()));
            log.info("Created demo user '{}' with role {}", demo.username(), demo.role());
        }
    }
}
