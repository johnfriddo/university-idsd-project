package it.unict.isd.solar.api;

import it.unict.isd.solar.dto.LoginRequest;
import it.unict.isd.solar.dto.TokenDto;
import it.unict.isd.solar.facade.AuthFacade;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoint of the login, the only one that does not need a token. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthFacade facade;

    public AuthController(AuthFacade facade) {
        this.facade = facade;
    }

    @PostMapping("/login")
    public TokenDto login(@Valid @RequestBody LoginRequest credentials) {
        return facade.login(credentials);
    }
}
