package it.unict.isd.solar.facade;

import it.unict.isd.solar.dto.TokenDto;
import it.unict.isd.solar.security.IssuedToken;
import it.unict.isd.solar.security.Permission;
import it.unict.isd.solar.security.Session;
import org.springframework.stereotype.Component;

/** Assembler (slide L5_RemoteFacadeDTO) of the login answer. */
@Component
public class TokenAssembler {

    static final String TOKEN_TYPE = "Bearer";

    public TokenDto writeDto(IssuedToken issued) {
        Session session = issued.session();
        return new TokenDto(issued.token(), TOKEN_TYPE, session.expiresAt(), session.username(),
                session.role().name(), session.role().permissions().stream().map(Permission::name).toList());
    }
}
