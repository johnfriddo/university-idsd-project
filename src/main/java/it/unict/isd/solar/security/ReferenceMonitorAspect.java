package it.unict.isd.solar.security;

import java.lang.reflect.Method;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Reference Monitor (slide L2), written as an aspect (slides L6, L7).
 *
 * <p>The pointcut catches every public method of the Remote Facade, whose methods expose the protected objects.
 * The {@code around} advice takes the place of the call: it reads the subject from the session, the rule from
 * {@link RequiresPermission}, and only if the role grants the permission lets the call {@code proceed()}.
 *
 * <ul>
 *   <li>Security is a crosscutting concern: without the aspect the same check would be repeated in every
 *       method (scattering) and mixed with the facade's own code (tangling).</li>
 *   <li>Spring applies the aspect through a proxy around the facade, which is the implementation the slides
 *       suggest for intercepting all the requests to the protected objects.</li>
 *   <li>A facade method without the annotation is denied to everyone: forgetting a rule closes access instead
 *       of opening it.</li>
 *   <li>The aspect runs before the facade's transaction starts ({@code @Order(0)}), so a denied call never
 *       touches the database.</li>
 * </ul>
 */
@Aspect
@Component
@Order(0)
public class ReferenceMonitorAspect {

    private static final Logger log = LoggerFactory.getLogger(ReferenceMonitorAspect.class);

    private final SessionContext sessions;

    public ReferenceMonitorAspect(SessionContext sessions) {
        this.sessions = sessions;
    }

    /** The requests to the protected objects: every public method of the Remote Facade. */
    @Pointcut("execution(public * it.unict.isd.solar.facade.SolarFacade.*(..))")
    void protectedOperation() {
    }

    @Around("protectedOperation()")
    public Object checkPermission(ProceedingJoinPoint call) throws Throwable {
        Method method = ((MethodSignature) call.getSignature()).getMethod();
        Session subject = sessions.current()
                .orElseThrow(() -> new AuthenticationException("No authenticated session"));
        RequiresPermission rule = method.getAnnotation(RequiresPermission.class);
        if (rule == null) {
            log.error("Access denied: {} has no @RequiresPermission", method.getName());
            throw new AccessDeniedException("Operation " + method.getName() + " is not allowed");
        }
        if (!subject.hasPermission(rule.value())) {
            log.warn("Access denied: user {} with role {} called {}, which requires {}",
                    subject.username(), subject.role(), method.getName(), rule.value());
            throw new AccessDeniedException("Permission " + rule.value() + " required");
        }
        return call.proceed();
    }
}
