package it.unict.isd.solar.security;

import java.util.Optional;
import java.util.function.Supplier;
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

    /**
     * Wraps a task so that it runs with the session of the calling thread, on whatever thread executes it. The
     * Batch Processor uses it to run the requests of a batch in parallel: without it, the worker threads would
     * have no session and the Reference Monitor would refuse every request. Only the caller's own session can be
     * passed on, never a different one.
     */
    public <T> Supplier<T> withCurrentSession(Supplier<T> task) {
        Session session = current.get();
        return () -> {
            Session previous = current.get();
            current.set(session);
            try {
                return task.get();
            } finally {
                if (previous == null) {
                    current.remove();
                } else {
                    current.set(previous);
                }
            }
        };
    }

    void set(Session session) {
        current.set(session);
    }

    void clear() {
        current.remove();
    }
}
