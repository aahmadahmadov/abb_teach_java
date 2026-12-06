package com.spring_boot.account_ms.idempotency;

import com.spring_boot.account_ms.controller.AccountController;
import com.spring_boot.account_ms.dto.request.CreateAccountRequest;
import com.spring_boot.account_ms.dto.response.AccountResponse;
import com.spring_boot.account_ms.enums.AccountStatus;
import com.spring_boot.account_ms.enums.Currency;
import com.spring_boot.account_ms.enums.ErrorCode;
import com.spring_boot.account_ms.enums.Role;
import com.spring_boot.account_ms.security.AuthUser;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IdempotencyAspectTest {

    private static final Long USER_ID = 2L;
    private static final String KEY = "aspect-key-0001";
    private static final String URI = "/api/accounts";
    private static final String PATH = "POST " + URI;
    private static final Duration TTL = Duration.ofHours(24);
    private static final AccountResponse ACCOUNT = new AccountResponse(1L, "AZ0000000000000001", Currency.AZN, BigDecimal.ZERO, AccountStatus.ACTIVE, USER_ID);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final MockHttpServletRequest request = new MockHttpServletRequest(HttpMethod.POST.name(), URI);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Mock
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Mock
    private ProceedingJoinPoint pjp;

    @Mock
    private MethodSignature signature;

    private IdempotencyAspect aspect;

    @BeforeEach
    void setUp() {
        IdempotencyProperties properties = new IdempotencyProperties(TTL);
        aspect = new IdempotencyAspect(idempotencyKeyRepository, properties, jsonMapper);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));
    }

    @AfterEach
    void clearContext() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    @Test
    void handle_newKey_savesClaimAndCompletesWithResponseStatus() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(ACCOUNT);

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(ACCOUNT);
        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeyRepository).save(captor.capture());
        IdempotencyKey saved = captor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getIdempotencyKey()).isEqualTo(KEY);
        assertThat(saved.getRequestPath()).isEqualTo(PATH);
        assertThat(saved.getRequestHash()).isEqualTo(hashOf(Currency.AZN));
        assertThat(saved.getStatus()).isEqualTo(IdempotencyStatus.COMPLETED);
        assertThat(saved.getResponseStatus()).isEqualTo(HttpStatus.CREATED.value());
        assertThat(saved.getResponseBody()).isEqualTo(jsonMapper.writeValueAsString(ACCOUNT));
        assertThat(saved.getExpiresAt()).isNotNull();
        assertThat(response.getHeader(IdempotencyAspect.REPLAYED_HEADER)).isNull();
    }

    @Test
    void handle_missingKey_throwsKeyMissing() {
        callCreateSignatureOnly();

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_MISSING);

        verifyNoInteractions(idempotencyKeyRepository);
    }

    @Test
    void handle_blankKey_throwsKeyMissing() {
        request.addHeader(IdempotencyAspect.HEADER, " ");
        callCreateSignatureOnly();

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_MISSING);
    }

    @Test
    void handle_badKeyFormat_throwsKeyInvalid() {
        request.addHeader(IdempotencyAspect.HEADER, "short");
        callCreateSignatureOnly();

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_INVALID);

        verifyNoInteractions(idempotencyKeyRepository);
    }

    @Test
    void handle_noAuthentication_throwsAccessDenied() {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        callCreateSignatureOnly();

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCESS_DENIED);

        verifyNoInteractions(idempotencyKeyRepository);
    }

    @Test
    void handle_serviceTokenWithoutUserId_throwsAccessDenied() {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(null);
        callCreateSignatureOnly();

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCESS_DENIED);

        verifyNoInteractions(idempotencyKeyRepository);
    }

    @Test
    void handle_methodThrows_deletesClaimAndRethrows() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        IdempotencyKey claim = new IdempotencyKey();
        when(idempotencyKeyRepository.saveAndFlush(any())).thenReturn(claim);
        when(pjp.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> aspect.handle(pjp)).isInstanceOf(IllegalStateException.class);

        verify(idempotencyKeyRepository).delete(claim);
        verify(idempotencyKeyRepository, never()).save(any());
    }

    @Test
    void handle_methodThrowsAndDeleteFails_rethrowsOriginalError() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        IdempotencyKey claim = new IdempotencyKey();
        IllegalStateException error = new IllegalStateException("boom");
        when(idempotencyKeyRepository.saveAndFlush(any())).thenReturn(claim);
        when(pjp.proceed()).thenThrow(error);
        doThrow(new IllegalStateException("db down")).when(idempotencyKeyRepository).delete(claim);

        assertThatThrownBy(() -> aspect.handle(pjp)).isSameAs(error);

        verify(idempotencyKeyRepository, never()).save(any());
    }

    @Test
    void handle_completeSaveFails_stillReturnsResult() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(ACCOUNT);
        when(idempotencyKeyRepository.save(any())).thenThrow(new IllegalStateException("db down"));

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(ACCOUNT);
    }

    @Test
    void handle_resultNotSerializable_stillReturnsResultWithoutSave() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        Unserializable unserializable = new Unserializable();
        when(idempotencyKeyRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(unserializable);

        Object result = aspect.handle(pjp);

        assertThat(result).isSameAs(unserializable);
        verify(idempotencyKeyRepository, never()).save(any());
        verify(idempotencyKeyRepository, never()).delete(any(IdempotencyKey.class));
    }

    @Test
    void handle_completedKey_returnsSavedResponseWithoutCallingMethod() throws Throwable {
        IdempotencyKey saved = completedKey(Currency.AZN);
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.of(saved));

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(ACCOUNT);
        assertThat(response.getHeader(IdempotencyAspect.REPLAYED_HEADER)).isEqualTo("true");
        verify(pjp, never()).proceed();
        verify(idempotencyKeyRepository, never()).saveAndFlush(any());
    }

    @Test
    void handle_insertLosesRaceToSameKey_replaysRowSavedByOtherRequest() throws Throwable {
        IdempotencyKey saved = completedKey(Currency.AZN);
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.empty(), Optional.of(saved));
        when(idempotencyKeyRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        Object result = aspect.handle(pjp);

        assertThat(result).isEqualTo(ACCOUNT);
        verify(pjp, never()).proceed();
    }

    @Test
    void handle_keyUsedWithOtherBody_throwsKeyReused() throws Throwable {
        IdempotencyKey saved = completedKey(Currency.USD);
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.of(saved));

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void handle_keyUsedOnOtherPath_throwsKeyReused() throws Throwable {
        IdempotencyKey saved = completedKey(Currency.AZN);
        saved.setRequestPath("POST /api/other");
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.of(saved));

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_KEY_REUSED);
    }

    @Test
    void handle_keyInProgress_throwsRequestInProgress() throws Throwable {
        IdempotencyKey saved = completedKey(Currency.AZN);
        saved.setStatus(IdempotencyStatus.IN_PROGRESS);
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.of(saved));

        assertThatThrownBy(() -> aspect.handle(pjp))
                .isInstanceOf(IdempotencyException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.IDEMPOTENCY_REQUEST_IN_PROGRESS);
    }

    @Test
    void handle_insertConflictButRowGone_rethrowsOriginalError() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        callCreate(Currency.AZN);
        DataIntegrityViolationException error = new DataIntegrityViolationException("duplicate");
        when(idempotencyKeyRepository.saveAndFlush(any())).thenThrow(error);
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> aspect.handle(pjp)).isSameAs(error);

        verify(pjp, never()).proceed();
    }

    @Test
    void handle_responseEntityResult_savesEntityStatusAndReplaysEntity() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        when(signature.getMethod()).thenReturn(SampleController.class.getMethod("accepted", CreateAccountRequest.class));
        when(pjp.getSignature()).thenReturn(signature);
        when(pjp.getArgs()).thenReturn(new Object[]{new CreateAccountRequest(Currency.AZN)});
        when(idempotencyKeyRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(ResponseEntity.status(HttpStatus.ACCEPTED).body(ACCOUNT));

        aspect.handle(pjp);
        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeyRepository).save(captor.capture());
        when(idempotencyKeyRepository.findByUserIdAndIdempotencyKey(USER_ID, KEY)).thenReturn(Optional.of(captor.getValue()));
        Object replayed = aspect.handle(pjp);

        assertThat(captor.getValue().getResponseStatus()).isEqualTo(HttpStatus.ACCEPTED.value());
        assertThat(replayed).isEqualTo(ResponseEntity.status(HttpStatus.ACCEPTED).body(ACCOUNT));
    }

    @Test
    void handle_noResponseStatus_savesOk() throws Throwable {
        request.addHeader(IdempotencyAspect.HEADER, KEY);
        signIn(USER_ID);
        when(signature.getMethod()).thenReturn(SampleController.class.getMethod("plain", CreateAccountRequest.class));
        when(pjp.getSignature()).thenReturn(signature);
        when(pjp.getArgs()).thenReturn(new Object[]{new CreateAccountRequest(Currency.AZN)});
        when(idempotencyKeyRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(pjp.proceed()).thenReturn(ACCOUNT);

        aspect.handle(pjp);

        ArgumentCaptor<IdempotencyKey> captor = ArgumentCaptor.forClass(IdempotencyKey.class);
        verify(idempotencyKeyRepository).save(captor.capture());
        assertThat(captor.getValue().getResponseStatus()).isEqualTo(HttpStatus.OK.value());
    }

    private void signIn(Long userId) {
        AuthUser authUser = new AuthUser(userId, "aysel@bank.az", Role.USER);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(authUser, null, List.of()));
    }

    private void callCreate(Currency currency) {
        callCreateSignatureOnly();
        when(pjp.getArgs()).thenReturn(args(currency));
    }

    private void callCreateSignatureOnly() {
        when(signature.getMethod()).thenReturn(createMethod());
        when(pjp.getSignature()).thenReturn(signature);
    }

    private Object[] args(Currency currency) {
        return new Object[]{null, new CreateAccountRequest(currency)};
    }

    private Method createMethod() {
        try {
            return AccountController.class.getMethod("create", AuthUser.class, CreateAccountRequest.class);
        } catch (NoSuchMethodException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private IdempotencyKey completedKey(Currency currency) throws Exception {
        IdempotencyKey saved = new IdempotencyKey();
        saved.setUserId(USER_ID);
        saved.setIdempotencyKey(KEY);
        saved.setRequestPath(PATH);
        saved.setRequestHash(hashOf(currency));
        saved.setStatus(IdempotencyStatus.COMPLETED);
        saved.setResponseStatus(HttpStatus.CREATED.value());
        saved.setResponseBody(jsonMapper.writeValueAsString(ACCOUNT));
        return saved;
    }

    private String hashOf(Currency currency) throws Exception {
        String text = PATH + " " + jsonMapper.writeValueAsString(new CreateAccountRequest(currency));
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    static class SampleController {

        public ResponseEntity<AccountResponse> accepted(@RequestBody CreateAccountRequest request) {
            return ResponseEntity.accepted().body(ACCOUNT);
        }

        public AccountResponse plain(@RequestBody CreateAccountRequest request) {
            return ACCOUNT;
        }
    }

    static class Unserializable {

        public String getValue() {
            throw new IllegalStateException("not serializable");
        }
    }
}
