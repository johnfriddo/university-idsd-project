package it.unict.isd.solar.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import it.unict.isd.solar.facade.SolarFacade;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** The aspect guards the facade even when it is called without going through HTTP. */
@SpringBootTest
class ReferenceMonitorAspectTest {

    @Autowired
    private SolarFacade facade;

    @Autowired
    private SessionContext sessions;

    @AfterEach
    void endSession() {
        sessions.clear();
    }

    @Test
    void theFacadeIsWrappedInAProxy() {
        assertThat(AopUtils.isAopProxy(facade)).isTrue();
    }

    @Test
    void everyPublicMethodOfTheFacadeDeclaresItsPermission() {
        Method[] unprotected = Arrays.stream(SolarFacade.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> !method.isAnnotationPresent(RequiresPermission.class))
                .toArray(Method[]::new);

        assertThat(unprotected).isEmpty();
    }

    @Test
    void refusesACallWithoutSession() {
        assertThatThrownBy(() -> facade.getPeriods()).isInstanceOf(AuthenticationException.class);
    }

    @Test
    void refusesACallWhoseRoleLacksThePermission() {
        sessions.set(session(Role.USER));

        assertThatThrownBy(() -> facade.getDayReadings(LocalDate.of(2017, 6, 1)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Permission READ_READINGS required");
    }

    @Test
    void letsThroughACallWhoseRoleHasThePermission() {
        sessions.set(session(Role.ANALYST));

        assertThat(facade.getDayReadings(LocalDate.of(2017, 6, 3)).readings()).isEmpty();
    }

    private static Session session(Role role) {
        return new Session("someone", role, "id", Instant.now().plusSeconds(60));
    }
}
