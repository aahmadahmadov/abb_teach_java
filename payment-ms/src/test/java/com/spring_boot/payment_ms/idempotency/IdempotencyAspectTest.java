package com.spring_boot.payment_ms.idempotency;

import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.security.AuthUser;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IdempotencyAspectTest {

    private static final String PATH = "/api/samples";
    private static final String REQUEST_PATH = HttpMethod.POST.name() + " " + PATH;
    private static final String KEY = "test-key-0001";
    private static final String EMAIL = "user@bank.az";
    private static final String BODY = "request-body";
    private static final String RESULT = "result";
    private static final String OTHER_HASH = "a".repeat(64);
    private static final String OTHER_PATH = "POST /api/other";
    private static final String DUPLICATE = "duplicate";
    private static final Duration TTL = Duration.ofHours(24);

    private final IdempotencyKeyRepository repository = mock(IdempotencyKeyRepository.class);
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final IdempotencyAspect aspect = new IdempotencyAspect(repository, new IdempotencyProperties(TTL), jsonMapper);

    private final MockHttpServletRequest request = new MockHttpServletRequest(HttpMethod.POST.name(), PATH);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUp() {
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
        authenticate(new AuthUser(USER_ID, EMAIL, Role.USER));
    }

    @AfterEach
    void cleanUp() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    @Test
    void handle_noKey_throwsKeyMissing() {
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_MISSING);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void handle_blankKey_throwsKeyMissing() {
        request.addHeader(IdempotencyAspect.HEADER, " ");

        assertThatThrownBy(() -> aspect.handle(joinPoint("entity", BODY)))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_MISSING);
    }

    @Test
    void handle_keyWithBadCharacters_throwsKeyInvalid() {
        request.addHeader(IdempotencyAspect.HEADER, "bad key!");

        assertThatThrownBy(() -> aspect.handle(joinPoint("entity", BODY)))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_INVALID);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void handle_callerWithoutUserId_throwsAccessDenied() {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        authenticate(new AuthUser(null, EMAIL, Role.SERVICE));

        assertThatThrownBy(() -> aspect.handle(joinPoint("entity", BODY)))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCESS_DENIED);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void handle_noAuthentication_throwsAccessDenied() {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> aspect.handle(joinPoint("entity", BODY)))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCESS_DENIED);
    }

    @Test
    void handle_responseEntityResult_savesCompletedWithEntityStatusAndBody() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);
        ResponseEntity<String> entity = ResponseEntity.status(HttpStatus.ACCEPTED).body(RESULT);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(entity);

        Object result = aspect.handle(pjp);

        assertThat(result).isSameAs(entity);
        IdempotencyKey saved = savedKey();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getIdempotencyKey()).isEqualTo(KEY);
        assertThat(saved.getRequestPath()).isEqualTo(REQUEST_PATH);
        assertThat(saved.getRequestHash()).hasSize(OTHER_HASH.length());
        assertThat(saved.getExpiresAt()).isAfter(LocalDateTime.now().plus(TTL).minusMinutes(1));
        assertThat(saved.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
        assertThat(saved.getResponseStatus()).isEqualTo(HttpStatus.ACCEPTED.value());
        assertThat(saved.getResponseBody()).isEqualTo(jsonMapper.writeValueAsString(RESULT));
    }

    @Test
    void handle_responseStatusAnnotation_savesAnnotationStatus() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("created", BODY);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(RESULT);

        aspect.handle(pjp);

        assertThat(savedKey().getResponseStatus()).isEqualTo(HttpStatus.CREATED.value());
    }

    @Test
    void handle_plainResultWithoutBody_savesOk() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("plain");
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(RESULT);

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(RESULT);
        assertThat(savedKey().getResponseStatus()).isEqualTo(HttpStatus.OK.value());
    }

    @Test
    void handle_methodThrows_deletesClaimAndRethrows() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);
        IllegalStateException error = new IllegalStateException(RESULT);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenThrow(error);

        assertThatThrownBy(() -> aspect.handle(pjp)).isSameAs(error);

        verify(repository).delete(any(IdempotencyKey.class));
        verify(repository, never()).save(any());
    }

    @Test
    void handle_completeSaveFails_stillReturnsResult() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("plain");
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(repository.save(any())).thenThrow(new IllegalStateException(RESULT));
        when(pjp.proceed()).thenReturn(RESULT);

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(RESULT);
    }

    @Test
    void handle_resultNotSerializable_stillReturnsResultWithoutSave() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("plain");
        Unserializable unserializable = new Unserializable();
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(unserializable);

        Object result = aspect.handle(pjp);

        assertThat(result).isSameAs(unserializable);
        verify(repository, never()).save(any());
        verify(repository, never()).delete(any(IdempotencyKey.class));
    }

    @Test
    void handle_methodThrowsAndDeleteFails_rethrowsOriginalError() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);
        IllegalStateException error = new IllegalStateException(RESULT);
        when(repository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenThrow(error);
        doThrow(new IllegalStateException(DUPLICATE)).when(repository).delete(any(IdempotencyKey.class));

        assertThatThrownBy(() -> aspect.handle(pjp)).isSameAs(error);

        verify(repository, never()).save(any());
    }

    @Test
    void handle_insertConflictButRowGone_rethrowsOriginalError() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);
        DataIntegrityViolationException error = new DataIntegrityViolationException(DUPLICATE);
        when(repository.saveAndFlush(any())).thenThrow(error);
        when(repository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> aspect.handle(pjp)).isSameAs(error);

        verify(pjp, never()).proceed();
    }

    @Test
    void handle_duplicateWithOtherBody_throwsKeyReused() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);
        IdempotencyKey stored = arrangeDuplicate(IdempotencyStatus.COMPLETED);
        stored.setRequestHash(OTHER_HASH);

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);

        verify(pjp, never()).proceed();
    }

    @Test
    void handle_duplicateWithOtherPath_throwsKeyReused() throws Exception {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        IdempotencyKey stored = arrangeDuplicate(IdempotencyStatus.COMPLETED);
        stored.setRequestPath(OTHER_PATH);

        assertThatThrownBy(() -> aspect.handle(joinPoint("entity", BODY)))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void handle_duplicateInProgress_throwsInProgress() throws Exception {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        arrangeDuplicate(IdempotencyStatus.IN_PROGRESS);

        assertThatThrownBy(() -> aspect.handle(joinPoint("entity", BODY)))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS);
    }

    @Test
    void handle_duplicateCompletedResponseEntity_replaysSavedStatusAndBody() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("entity", BODY);
        IdempotencyKey stored = arrangeDuplicate(IdempotencyStatus.COMPLETED);
        stored.setResponseStatus(HttpStatus.CREATED.value());
        stored.setResponseBody(jsonMapper.writeValueAsString(RESULT));

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(ResponseEntity.status(HttpStatus.CREATED).body(RESULT));
        assertThat(response.getHeader(IdempotencyAspect.REPLAYED_HEADER)).isEqualTo(Boolean.TRUE.toString());
        verify(pjp, never()).proceed();
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void handle_insertLosesRaceToSameKey_replaysRowSavedByOtherRequest() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("created", BODY);
        IdempotencyKey stored = new IdempotencyKey();
        stored.setStatus(IdempotencyStatus.COMPLETED);
        stored.setRequestPath(REQUEST_PATH);
        stored.setRequestHash(hashOf(BODY));
        stored.setResponseStatus(HttpStatus.CREATED.value());
        stored.setResponseBody(jsonMapper.writeValueAsString(RESULT));
        when(repository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.empty(), Optional.of(stored));
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException(DUPLICATE));

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(RESULT);
        verify(pjp, never()).proceed();
    }

    @Test
    void handle_duplicateCompletedPlain_replaysBody() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        ProceedingJoinPoint pjp = joinPoint("created", BODY);
        IdempotencyKey stored = arrangeDuplicate(IdempotencyStatus.COMPLETED);
        stored.setResponseStatus(HttpStatus.CREATED.value());
        stored.setResponseBody(jsonMapper.writeValueAsString(RESULT));

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(RESULT);
        assertThat(response.getHeader(IdempotencyAspect.REPLAYED_HEADER)).isEqualTo(Boolean.TRUE.toString());
    }

    private IdempotencyKey arrangeDuplicate(IdempotencyStatus status) throws Exception {
        IdempotencyKey stored = new IdempotencyKey();
        stored.setStatus(status);
        stored.setRequestPath(REQUEST_PATH);
        stored.setRequestHash(hashOf(BODY));
        when(repository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.of(stored));
        return stored;
    }

    private String hashOf(String body) throws Exception {
        String text = REQUEST_PATH + " " + jsonMapper.writeValueAsString(body);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    private IdempotencyKey savedKey() {
        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    private void authenticate(AuthUser authUser) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(authUser, null, List.of()));
    }

    private ProceedingJoinPoint joinPoint(String methodName, Object... args) {
        Method method = null;
        for (Method candidate : SampleController.class.getDeclaredMethods()) {
            if (candidate.getName().equals(methodName)) {
                method = candidate;
            }
        }

        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(method);

        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getSignature()).thenReturn(signature);
        when(pjp.getArgs()).thenReturn(args);
        return pjp;
    }

    static class SampleController {

        ResponseEntity<String> entity(@RequestBody String body) {
            return null;
        }

        @ResponseStatus(HttpStatus.CREATED)
        String created(@RequestBody String body) {
            return null;
        }

        String plain() {
            return null;
        }
    }

    static class Unserializable {

        public String getValue() {
            throw new IllegalStateException(RESULT);
        }
    }
}
