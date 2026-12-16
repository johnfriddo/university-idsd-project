package it.unict.isd.solar.security;

import com.auth0.jwt.interfaces.DecodedJWT;
import java.lang.reflect.Method;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reference Monitor (slide L2), written as an aspect (slides L6, L7): every request to a protected object passes
 * through it.
 *
 * <p>The pointcut catches every public method of the Remote Facade except the login. The {@code around} advice
 * takes the place of the call: it authenticates the subject from the token of the request (401 if missing or not
 * valid), reads the rule from {@link RequiresRole}, and lets the call {@code proceed()} only if the role includes
 * the required one (403 otherwise).
 *
 * <ul>
 *   <li>Security is a crosscutting concern: without the aspect the same check would be repeated in every method
 *       (scattering) and mixed with the facade's own code (tangling).</li>
 *   <li>A facade method without the annotation is denied to everyone: forgetting a rule closes access instead of
 *       opening it.</li>
 * </ul>
 */
@Aspect
@Component
@Order(0)
public class ReferenceMonitor {

    private static final Logger log = LoggerFactory.getLogger(ReferenceMonitor.class);

    private final AuthService auth;

    public ReferenceMonitor(AuthService auth) {
        this.auth = auth;
    }

    /** The requests to the protected objects: the public methods of the Remote Facade, except the login. */
    @Pointcut("execution(public * it.unict.isd.solar.facade.SolarFacade.*(..))"
            + " && !execution(* it.unict.isd.solar.facade.SolarFacade.login(..))")
    void protectedOperation() {
    }

    @Around("protectedOperation()")
    public Object checkAccess(ProceedingJoinPoint call) throws Throwable {
        Method method = ((MethodSignature) call.getSignature()).getMethod();
        DecodedJWT subject = auth.currentSession();
        Role role = AuthService.roleOf(subject);
        RequiresRole rule = method.getAnnotation(RequiresRole.class);
        if (rule == null) {
            log.error("Access denied: {} has no @RequiresRole", method.getName());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Operation " + method.getName() + " not allowed");
        }
        if (!role.includes(rule.value())) {
            log.warn("Access denied: user {} with role {} called {}, which requires {}",
                    subject.getSubject(), role, method.getName(), rule.value());
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Role " + rule.value() + " required");
        }
        return call.proceed();
    }
}
