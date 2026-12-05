package it.unict.isd.solar.facade;

import it.unict.isd.solar.dto.LoginRequest;
import it.unict.isd.solar.dto.TokenDto;
import it.unict.isd.solar.security.Authenticator;
import org.springframework.stereotype.Component;

/**
 * Remote Facade of the login (UC1). It is the only operation open to clients without a token, so it is kept
 * apart from {@link SolarFacade}, whose methods are all protected by the Reference Monitor.
 */
@Component
public class AuthFacade {

    private final Authenticator authenticator;
    private final TokenAssembler assembler;

    public AuthFacade(Authenticator authenticator, TokenAssembler assembler) {
        this.authenticator = authenticator;
        this.assembler = assembler;
    }

    public TokenDto login(LoginRequest credentials) {
        return assembler.writeDto(authenticator.login(credentials.username(), credentials.password()));
    }
}
