package it.unict.isd.solar.security;

import java.time.Instant;

/**
 * Session of the Role-Based Access Control pattern (slide L3): who the user is and which role is active.
 *
 * <p>The server keeps no sessions. A Session is rebuilt at each request from the JWT the client sends, which
 * carries these values signed by the server: this is the Client Session State of slide L6.
 *
 * @param username  the authenticated user ({@code sub} claim)
 * @param role      the active role
 * @param tokenId   the unique id of the token ({@code jti} claim)
 * @param expiresAt when the token stops being valid ({@code exp} claim)
 */
public record Session(String username, Role role, String tokenId, Instant expiresAt) {

    public boolean hasPermission(Permission permission) {
        return role.hasPermission(permission);
    }
}
