package it.unict.isd.solar.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Checks the identity of the client on every API request except the login, before anything else is done
 * (slide L5_Auth-hash: first verify identity, then authorizations, then process the request).
 *
 * <p>The request must carry {@code Authorization: Bearer <token>}. A valid token becomes the {@link Session}
 * of the request; a missing or invalid one stops the request with 401.
 */
@Component
public class AuthenticationInterceptor implements HandlerInterceptor {

    private static final String BEARER = "Bearer ";

    private final TokenService tokens;
    private final SessionContext sessions;

    public AuthenticationInterceptor(TokenService tokens, SessionContext sessions) {
        this.tokens = tokens;
        this.sessions = sessions;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
            throw new AuthenticationException("Missing bearer token");
        }
        sessions.set(tokens.verify(header.substring(BEARER.length()).trim()));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
            Exception ex) {
        sessions.clear();
    }
}
