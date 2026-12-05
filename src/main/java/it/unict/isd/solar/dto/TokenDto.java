package it.unict.isd.solar.dto;

import java.time.Instant;
import java.util.List;

/**
 * Answer to a successful login.
 *
 * @param token       the JWT to send in {@code Authorization: Bearer <token>}
 * @param tokenType   always {@code Bearer}
 * @param expiresAt   when the token stops being valid
 * @param username    the authenticated user
 * @param role        USER, ANALYST or ADMIN
 * @param permissions the permissions of the role, so the client shows only the functions it may use; the server
 *                    checks them again at each request
 */
public record TokenDto(String token, String tokenType, Instant expiresAt, String username, String role,
        List<String> permissions) {
}
