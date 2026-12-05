package it.unict.isd.solar.security;

import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * The session of the request being served, rebuilt from its token by {@link AuthenticationInterceptor} and read
 * by {@link ReferenceMonitorAspect}. Each request is served by one thread, so the session is kept per thread
 * and removed when the request ends.
 */
@Component
public class SessionContext {

    private final ThreadLocal<Session> current = new ThreadLocal<>();

    public Optional<Session> current() {
        return Optional.ofNullable(current.get());
    }

    void set(Session session) {
        current.set(session);
    }

    void clear() {
        current.remove();
    }
}
