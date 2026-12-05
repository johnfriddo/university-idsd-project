package it.unict.isd.solar.dto;

import jakarta.validation.constraints.NotBlank;

/** Credentials sent to the login. */
public record LoginRequest(@NotBlank String username, @NotBlank String password) {

    /** Never prints the password, for instance in a log. */
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + "]";
    }
}
