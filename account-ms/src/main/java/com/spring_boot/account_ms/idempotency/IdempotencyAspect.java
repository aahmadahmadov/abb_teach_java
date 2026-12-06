package com.spring_boot.account_ms.idempotency;

import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class IdempotencyAspect {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private static final Pattern VALID_KEY = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final IdempotencyProperties idempotencyProperties;
    private final JsonMapper jsonMapper;

    @Around("@annotation(com.spring_boot.account_ms.idempotency.Idempotent)")
    public Object handle(ProceedingJoinPoint pjp) throws Throwable {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
        HttpServletRequest request = attributes.getRequest();
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();

        String key = readKey(request);
        Long userId = currentUserId();
        String path = request.getMethod() + " " + request.getRequestURI();
        String hash = hash(path, findRequestBody(pjp, method));

        Optional<IdempotencyKey> existing = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, key);
        if (existing.isPresent()) {
            return replay(existing.get(), key, path, hash, method, attributes.getResponse());
        }

        IdempotencyKey claim = new IdempotencyKey();
        claim.setUserId(userId);
        claim.setIdempotencyKey(key);
        claim.setRequestPath(path);
        claim.setRequestHash(hash);
        claim.setStatus(IdempotencyStatus.IN_PROGRESS);
        claim.setExpiresAt(LocalDateTime.now().plus(idempotencyProperties.ttl()));

        try {
            claim = idempotencyKeyRepository.saveAndFlush(claim);
        } catch (DataIntegrityViolationException ex) {
            IdempotencyKey saved = idempotencyKeyRepository.findByUserIdAndIdempotencyKey(userId, key).orElseThrow(() -> ex);
            return replay(saved, key, path, hash, method, attributes.getResponse());
        }

        Object result;
        try {
            result = pjp.proceed();
        } catch (Throwable ex) {
            deleteClaim(claim);
            throw ex;
        }

        complete(claim, method, result);

        return result;
    }

    private String readKey(HttpServletRequest request) {
        String key = request.getHeader(HEADER);

        if (key == null || key.isBlank()) {
            throw new IdempotencyException(ErrorCode.IDEMPOTENCY_KEY_MISSING);
        }

        if (!VALID_KEY.matcher(key).matches()) {
            throw new IdempotencyException(ErrorCode.IDEMPOTENCY_KEY_INVALID);
        }

        return key;
    }

    private Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !(authentication.getPrincipal() instanceof AuthUser authUser) || authUser.id() == null) {
            throw new IdempotencyException(ErrorCode.ACCESS_DENIED);
        }

        return authUser.id();
    }

    private Object findRequestBody(ProceedingJoinPoint pjp, Method method) {
        Parameter[] parameters = method.getParameters();

        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].isAnnotationPresent(RequestBody.class)) {
                return pjp.getArgs()[i];
            }
        }

        return null;
    }

    private String hash(String path, Object body) throws NoSuchAlgorithmException {
        String text = path + " " + jsonMapper.writeValueAsString(body);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");

        return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    private void deleteClaim(IdempotencyKey claim) {
        try {
            idempotencyKeyRepository.delete(claim);
        } catch (RuntimeException ex) {
            log.warn("Idempotency key not deleted: id={}, cause={}", claim.getId(), ex.getClass().getSimpleName());
        }
    }

    private Object replay(IdempotencyKey saved, String key, String path, String hash, Method method, HttpServletResponse response) {
        if (!saved.getRequestHash().equals(hash) || !saved.getRequestPath().equals(path)) {
            throw new IdempotencyException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
        }

        if (saved.getStatus() == IdempotencyStatus.IN_PROGRESS) {
            throw new IdempotencyException(ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS);
        }

        log.info("Idempotent replay: key={}, path={}", key, path);
        response.setHeader(REPLAYED_HEADER, "true");

        if (method.getReturnType() == ResponseEntity.class) {
            Type bodyType = ((ParameterizedType) method.getGenericReturnType()).getActualTypeArguments()[0];
            Object body = jsonMapper.readValue(saved.getResponseBody(), jsonMapper.constructType(bodyType));
            return ResponseEntity.status(saved.getResponseStatus()).body(body);
        }

        return jsonMapper.readValue(saved.getResponseBody(), jsonMapper.constructType(method.getGenericReturnType()));
    }

    private void complete(IdempotencyKey claim, Method method, Object result) {
        int status = HttpStatus.OK.value();
        Object body = result;

        ResponseStatus responseStatus = AnnotatedElementUtils.findMergedAnnotation(method, ResponseStatus.class);
        if (responseStatus != null) {
            status = responseStatus.code().value();
        }

        if (result instanceof ResponseEntity<?> entity) {
            status = entity.getStatusCode().value();
            body = entity.getBody();
        }

        try {
            claim.setStatus(IdempotencyStatus.COMPLETED);
            claim.setResponseStatus(status);
            claim.setResponseBody(jsonMapper.writeValueAsString(body));
            idempotencyKeyRepository.save(claim);
        } catch (RuntimeException ex) {
            log.error("Idempotency key not completed: id={}, cause={}", claim.getId(), ex.getClass().getSimpleName());
        }
    }
}
