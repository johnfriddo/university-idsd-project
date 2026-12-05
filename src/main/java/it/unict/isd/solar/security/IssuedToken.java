package it.unict.isd.solar.security;

/**
 * A token just created at login: the signed JWT to give to the client and the session it carries.
 *
 * @param token   the JWT, in its compact form {@code header.payload.signature}
 * @param session the values written in the token
 */
public record IssuedToken(String token, Session session) {
}
