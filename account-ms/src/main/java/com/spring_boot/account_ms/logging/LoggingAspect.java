package com.spring_boot.account_ms.logging;

import com.spring_boot.account_ms.exception.BaseException;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;

@Slf4j
@Aspect
@Component
public class LoggingAspect {

    public static final String MASK = "***";

    private static final Set<String> SECRET_PARAMS = Set.of("password", "accessToken", "authorization");

    @Pointcut("within(com.spring_boot.account_ms.controller..*)")
    public void controllerLayer() {
    }

    @Pointcut("within(com.spring_boot.account_ms.service..*)")
    public void serviceLayer() {
    }

    @Pointcut("execution(* com.spring_boot.account_ms.client..*Client.*(..))")
    public void clientLayer() {
    }

    @Around("controllerLayer() || serviceLayer() || clientLayer()")
    public Object logAround(ProceedingJoinPoint pjp) throws Throwable {

        String method = pjp.getSignature().getDeclaringType().getSimpleName() + "." + pjp.getSignature().getName();

        String typeName = pjp.getSignature().getDeclaringTypeName();
        boolean info = typeName.contains(".controller.") || typeName.contains(".client.");

        if (log.isDebugEnabled()) {
            log.debug("--> " + method + " args=" + Arrays.toString(maskSecrets(pjp)));
        } else {
            write(info, "--> " + method);
        }

        long start = System.currentTimeMillis();

        try {

            Object result = pjp.proceed();

            write(info, "<-- " + method + " (" + (System.currentTimeMillis() - start) + " ms)");

            return result;
        } catch (Throwable ex) {
            String error = ex.getClass().getSimpleName();

            if (ex instanceof BaseException baseException) {
                error = error + " " + baseException.getErrorCode().getCode();
            }

            write(info, "<x- " + method + " (" + (System.currentTimeMillis() - start) + " ms) " + error);

            throw ex;
        }
    }

    private Object[] maskSecrets(ProceedingJoinPoint pjp) {

        String[] names = ((MethodSignature) pjp.getSignature()).getParameterNames();
        Object[] args = pjp.getArgs().clone();

        for (int i = 0; i < args.length; i++) {
            if (names != null && SECRET_PARAMS.contains(names[i])) {
                args[i] = MASK;
            }
        }

        return args;
    }

    private void write(boolean info, String message) {

        if (info) {
            log.info(message);
        } else {
            log.debug(message);
        }
    }
}
