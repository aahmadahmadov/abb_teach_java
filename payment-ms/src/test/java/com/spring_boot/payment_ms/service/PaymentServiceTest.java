package com.spring_boot.payment_ms.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.spring_boot.payment_ms.client.account.AccountClient;
import com.spring_boot.payment_ms.client.account.dto.AccountResponse;
import com.spring_boot.payment_ms.client.account.dto.DebitRequest;
import com.spring_boot.payment_ms.config.PaginationProperties;
import com.spring_boot.payment_ms.dto.request.CreatePaymentRequest;
import com.spring_boot.payment_ms.dto.response.CursorPageResponse;
import com.spring_boot.payment_ms.dto.response.PaymentResponse;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.exception.AccountNotFoundException;
import com.spring_boot.payment_ms.exception.AccountServiceUnavailableException;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.BaseException;
import com.spring_boot.payment_ms.exception.ConflictException;
import com.spring_boot.payment_ms.exception.ForbiddenException;
import com.spring_boot.payment_ms.exception.NotFoundException;
import com.spring_boot.payment_ms.exception.UnauthorizedException;
import com.spring_boot.payment_ms.mapper.PaymentMapper;
import com.spring_boot.payment_ms.pagination.CursorCodec;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.security.AuthUser;
import com.spring_boot.payment_ms.security.jwt.ServiceTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.Limit;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.ADMIN_ID;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.DESCRIPTION;
import static com.spring_boot.payment_ms.TestData.OTHER_USER_ID;
import static com.spring_boot.payment_ms.TestData.PAYMENT_ID;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.SERVICE_TOKEN;
import static com.spring_boot.payment_ms.TestData.UNKNOWN_PAYMENT_ID;
import static com.spring_boot.payment_ms.TestData.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final int DEFAULT_SIZE = 2;
    private static final int MAX_SIZE = 3;
    private static final String EMAIL = "user@bank.az";
    private static final AuthUser USER = new AuthUser(USER_ID, EMAIL, Role.USER);
    private static final AuthUser OTHER_USER = new AuthUser(OTHER_USER_ID, EMAIL, Role.USER);
    private static final AuthUser ADMIN = new AuthUser(ADMIN_ID, EMAIL, Role.ADMIN);

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private AccountClient accountClient;

    @Mock
    private PaymentMapper paymentMapper;

    @Mock
    private ServiceTokenProvider serviceTokenProvider;

    @Spy
    private PaginationProperties paginationProperties = new PaginationProperties(DEFAULT_SIZE, MAX_SIZE);

    @InjectMocks
    private PaymentService paymentService;

    private final Logger logger = (Logger) LoggerFactory.getLogger(PaymentService.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachAppender() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
    }

    @Test
    void create_activeAccountAndDebitOk_savesPendingThenCompleted() {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = payment(PAYMENT_ID);
        PaymentResponse response = createResponse(PaymentStatus.COMPLETED);
        List<PaymentStatus> savedStatuses = arrangeCreate(request, payment);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.create(request);

        assertThat(result).isEqualTo(response);
        assertThat(payment.getAccountId()).isEqualTo(ACCOUNT_ID);
        assertThat(payment.getUserId()).isEqualTo(USER_ID);
        assertThat(payment.getReference()).isNotNull();
        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING, PaymentStatus.COMPLETED);
        verify(accountClient).debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment));
    }

    @ParameterizedTest
    @MethodSource("debitRejected")
    void create_debitRejected_savesFailedAndRethrows(BaseException debitError) {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = payment(PAYMENT_ID);
        List<PaymentStatus> savedStatuses = arrangeCreate(request, payment);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(anyString(), anyString(), any())).thenThrow(debitError);

        assertThatThrownBy(() -> paymentService.create(request)).isSameAs(debitError);

        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING, PaymentStatus.FAILED);
        verify(paymentMapper, never()).toResponse(any());
    }

    @ParameterizedTest
    @MethodSource("debitOutcomeUnknown")
    void create_debitOutcomeUnknown_leavesPendingAndReturnsPending(RuntimeException debitError) {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = payment(PAYMENT_ID);
        PaymentResponse response = createResponse(PaymentStatus.PENDING);
        List<PaymentStatus> savedStatuses = arrangeCreate(request, payment);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(anyString(), anyString(), any())).thenThrow(debitError);
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.create(request);

        assertThat(result).isEqualTo(response);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING);
    }

    @Test
    void create_completedSaveFails_returnsPending() {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = payment(PAYMENT_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        PaymentResponse response = createResponse(PaymentStatus.PENDING);
        List<PaymentStatus> savedStatuses = new ArrayList<>();
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.ACTIVE, Currency.AZN));
        when(paymentMapper.toEntity(request)).thenReturn(payment);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(paymentRepository.save(payment)).thenAnswer(invocation -> {
            savedStatuses.add(payment.getStatus());
            if (payment.getStatus() == PaymentStatus.COMPLETED) {
                throw new ObjectOptimisticLockingFailureException(Payment.class, PAYMENT_ID);
            }
            return payment;
        });
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.create(request);

        assertThat(result).isEqualTo(response);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING, PaymentStatus.COMPLETED);
        verify(accountClient).debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment));
    }

    @Test
    void create_debitRejectedAndFailedSaveFails_returnsPendingInsteadOfError() {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = payment(PAYMENT_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        PaymentResponse response = createResponse(PaymentStatus.PENDING);
        List<PaymentStatus> savedStatuses = new ArrayList<>();
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.ACTIVE, Currency.AZN));
        when(paymentMapper.toEntity(request)).thenReturn(payment);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(anyString(), anyString(), any()))
                .thenThrow(new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, REMOTE_MESSAGE));
        when(paymentRepository.save(payment)).thenAnswer(invocation -> {
            savedStatuses.add(payment.getStatus());
            if (payment.getStatus() == PaymentStatus.FAILED) {
                throw new DataAccessResourceFailureException(REMOTE_MESSAGE);
            }
            return payment;
        });
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.create(request);

        assertThat(result).isEqualTo(response);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING, PaymentStatus.FAILED);
        assertThat(appender.list).extracting(ILoggingEvent::getFormattedMessage)
                .anyMatch(message -> message.contains(String.valueOf(PAYMENT_ID)) && message.contains(DataAccessResourceFailureException.class.getSimpleName()));
    }

    static Stream<BaseException> debitRejected() {
        return Stream.of(
                new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, REMOTE_MESSAGE),
                new AccountNotFoundException(REMOTE_MESSAGE));
    }

    static Stream<RuntimeException> debitOutcomeUnknown() {
        return Stream.of(
                new UnauthorizedException(ErrorCode.ACCOUNT_UNAUTHORIZED, REMOTE_MESSAGE),
                new ForbiddenException(ErrorCode.ACCOUNT_FORBIDDEN, REMOTE_MESSAGE),
                new ConflictException(ErrorCode.ACCOUNT_CONFLICT, REMOTE_MESSAGE),
                new AccountServiceUnavailableException(REMOTE_MESSAGE),
                new AccountServiceUnavailableException(ErrorCode.ACCOUNT_SERVICE_UNREACHABLE),
                new AccountServiceUnavailableException(ErrorCode.ACCOUNT_CIRCUIT_OPEN),
                new IllegalStateException(REMOTE_MESSAGE));
    }

    @Test
    void create_accountNotActive_throwsBadRequest() {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.BLOCKED, Currency.AZN));

        assertThatThrownBy(() -> paymentService.create(request))
                .isInstanceOf(BadRequestException.class)
                .hasFieldOrPropertyWithValue("args", new Object[]{ACCOUNT_NUMBER, AccountStatus.BLOCKED.name()})
                .extracting("errorCode")
                .isEqualTo(ErrorCode.ACCOUNT_NOT_ACTIVE);

        verify(paymentRepository, never()).save(any());
        verify(accountClient, never()).debit(any(), any(), any());
    }

    @Test
    void create_currencyMismatch_throwsBadRequest() {
        CreatePaymentRequest request = createRequest(Currency.USD);
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.ACTIVE, Currency.AZN));

        assertThatThrownBy(() -> paymentService.create(request))
                .isInstanceOf(BadRequestException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.CURRENCY_MISMATCH);

        verify(paymentRepository, never()).save(any());
        verify(accountClient, never()).debit(any(), any(), any());
    }

    @Test
    void retryDebit_debitOk_savesCompletedWithSameReference() {
        Payment payment = pendingPayment();
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(paymentRepository.save(payment)).thenReturn(payment);

        paymentService.retryDebit(payment);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.COMPLETED);
        verify(accountClient).debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment));
    }

    @Test
    void retryDebit_debitRejected_savesFailedAndRethrows() {
        Payment payment = pendingPayment();
        BadRequestException debitError = new BadRequestException(ErrorCode.ACCOUNT_REQUEST_REJECTED, REMOTE_MESSAGE);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment))).thenThrow(debitError);

        assertThatThrownBy(() -> paymentService.retryDebit(payment)).isSameAs(debitError);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(paymentRepository).save(payment);
    }

    @Test
    void retryDebit_debitRejectedAndFailedSaveFails_leavesPendingWithoutThrowing() {
        Payment payment = pendingPayment();
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment)))
                .thenThrow(new AccountNotFoundException(REMOTE_MESSAGE));
        when(paymentRepository.save(payment)).thenThrow(new DataAccessResourceFailureException(REMOTE_MESSAGE));

        assertThatCode(() -> paymentService.retryDebit(payment)).doesNotThrowAnyException();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentRepository).save(payment);
    }

    static Stream<BaseException> serviceTokenRejected() {
        return Stream.of(
                new UnauthorizedException(ErrorCode.ACCOUNT_UNAUTHORIZED, REMOTE_MESSAGE),
                new ForbiddenException(ErrorCode.ACCOUNT_FORBIDDEN, REMOTE_MESSAGE));
    }

    @ParameterizedTest
    @MethodSource("serviceTokenRejected")
    void retryDebit_serviceTokenRejected_leavesPendingAndLogsErrorWithCode(BaseException debitError) {
        Payment payment = pendingPayment();
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment))).thenThrow(debitError);

        paymentService.retryDebit(payment);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentRepository, never()).save(any());
        assertThat(appender.list).filteredOn(event -> event.getLevel() == Level.ERROR).singleElement()
                .extracting(ILoggingEvent::getFormattedMessage).asString()
                .contains("service token rejected by account-ms", debitError.getErrorCode().getCode());
    }

    @Test
    void retryDebit_debitOutcomeUnknown_leavesPendingWithoutSave() {
        Payment payment = pendingPayment();
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.debit(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment)))
                .thenThrow(new AccountServiceUnavailableException(REMOTE_MESSAGE));

        paymentService.retryDebit(payment);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(paymentRepository, never()).save(any());
        assertThat(appender.list).extracting(ILoggingEvent::getLevel).doesNotContain(Level.ERROR);
    }

    @Test
    void claimExpiry_saveOk_savesExpiring() {
        Payment payment = pendingPayment();
        List<PaymentStatus> savedStatuses = new ArrayList<>();
        when(paymentRepository.save(payment)).thenAnswer(invocation -> {
            savedStatuses.add(payment.getStatus());
            return payment;
        });

        paymentService.claimExpiry(payment);

        assertThat(savedStatuses).containsExactly(PaymentStatus.EXPIRING);
    }

    @Test
    void claimExpiry_changedByAnotherProcess_skipsWithoutError() {
        Payment payment = pendingPayment();
        when(paymentRepository.save(payment)).thenThrow(new ObjectOptimisticLockingFailureException(Payment.class, PAYMENT_ID));

        assertThatCode(() -> paymentService.claimExpiry(payment)).doesNotThrowAnyException();

        verify(paymentRepository).save(payment);
        verify(accountClient, never()).reverse(any(), any(), any());
    }

    @Test
    void expire_reverseOk_savesExpired() {
        Payment payment = pendingPayment();
        payment.setStatus(PaymentStatus.EXPIRING);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);

        paymentService.expire(payment);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.EXPIRED);
        verify(accountClient).reverse(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment));
        verify(paymentRepository).save(payment);
    }

    @Test
    void expire_reverseFails_leavesExpiringAndRethrows() {
        Payment payment = pendingPayment();
        payment.setStatus(PaymentStatus.EXPIRING);
        AccountServiceUnavailableException reverseError = new AccountServiceUnavailableException(REMOTE_MESSAGE);
        when(serviceTokenProvider.bearer()).thenReturn(SERVICE_TOKEN);
        when(accountClient.reverse(SERVICE_TOKEN, ACCOUNT_NUMBER, debitRequest(payment))).thenThrow(reverseError);

        assertThatThrownBy(() -> paymentService.expire(payment)).isSameAs(reverseError);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.EXPIRING);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void getById_ownPayment_returnsPayment() {
        Payment payment = ownedPayment(USER_ID);
        PaymentResponse response = createResponse(PaymentStatus.COMPLETED);
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment));
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.getById(PAYMENT_ID, USER);

        assertThat(result).isEqualTo(response);
    }

    @Test
    void getById_otherUsersPayment_throwsNotFound() {
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(ownedPayment(USER_ID)));

        assertThatThrownBy(() -> paymentService.getById(PAYMENT_ID, OTHER_USER))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("args", new Object[]{String.valueOf(PAYMENT_ID)})
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PAYMENT_NOT_FOUND);

        verify(paymentMapper, never()).toResponse(any());
    }

    @Test
    void getById_adminAndOtherUsersPayment_returnsPayment() {
        Payment payment = ownedPayment(USER_ID);
        PaymentResponse response = createResponse(PaymentStatus.COMPLETED);
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment));
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.getById(PAYMENT_ID, ADMIN);

        assertThat(result).isEqualTo(response);
    }

    @Test
    void getById_notFound_throwsNotFound() {
        when(paymentRepository.findById(UNKNOWN_PAYMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getById(UNKNOWN_PAYMENT_ID, ADMIN))
                .isInstanceOf(NotFoundException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PAYMENT_NOT_FOUND);
    }

    @Test
    void getByAccountNumber_adminNoCursor_readsAllRowsWithSizePlusOne() {
        when(paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(DEFAULT_SIZE + 1)))
                .thenReturn(List.of(payment(14L), payment(8L), payment(2L)));
        when(paymentMapper.toResponse(any())).thenReturn(createResponse(PaymentStatus.COMPLETED));

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, null, null, ADMIN);

        assertThat(result.content()).hasSize(DEFAULT_SIZE);
        assertThat(result.nextCursor()).isEqualTo(CursorCodec.encode(8L));
        verify(paymentRepository, never()).findByAccountNumberAndUserIdOrderByIdDesc(any(), any(), any());
    }

    @Test
    void getByAccountNumber_adminWithCursor_readsRowsBelowCursorWithClampedSize() {
        when(paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, 14L, Limit.of(MAX_SIZE + 1)))
                .thenReturn(List.of(payment(8L)));
        when(paymentMapper.toResponse(any())).thenReturn(createResponse(PaymentStatus.COMPLETED));

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, CursorCodec.encode(14L), MAX_SIZE * 10, ADMIN);

        assertThat(result.content()).hasSize(1);
        assertThat(result.hasNext()).isFalse();
        verify(paymentRepository, never()).findByAccountNumberOrderByIdDesc(any(), any());
    }

    @Test
    void getByAccountNumber_userNoCursor_readsOnlyOwnRows() {
        when(paymentRepository.findByAccountNumberAndUserIdOrderByIdDesc(ACCOUNT_NUMBER, USER_ID, Limit.of(DEFAULT_SIZE + 1)))
                .thenReturn(List.of(payment(14L)));
        when(paymentMapper.toResponse(any())).thenReturn(createResponse(PaymentStatus.COMPLETED));

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, null, null, USER);

        assertThat(result.content()).hasSize(1);
        verify(paymentRepository, never()).findByAccountNumberOrderByIdDesc(any(), any());
    }

    @Test
    void getByAccountNumber_userWithCursor_readsOwnRowsBelowCursor() {
        when(paymentRepository.findByAccountNumberAndUserIdAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, USER_ID, 14L, Limit.of(DEFAULT_SIZE + 1)))
                .thenReturn(List.of());

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, CursorCodec.encode(14L), null, USER);

        assertThat(result.content()).isEmpty();
        assertThat(result.hasNext()).isFalse();
        verify(paymentRepository, never()).findByAccountNumberAndIdLessThanOrderByIdDesc(any(), any(), any());
    }

    private Payment payment(Long id) {
        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "id", id);
        return payment;
    }

    private Payment ownedPayment(Long userId) {
        Payment payment = payment(PAYMENT_ID);
        payment.setUserId(userId);
        return payment;
    }

    private Payment pendingPayment() {
        Payment payment = ownedPayment(USER_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        payment.setReference(UUID.randomUUID());
        payment.setStatus(PaymentStatus.PENDING);
        return payment;
    }

    private DebitRequest debitRequest(Payment payment) {
        return new DebitRequest(payment.getAmount(), payment.getReference().toString());
    }

    private List<PaymentStatus> arrangeCreate(CreatePaymentRequest request, Payment payment) {
        payment.setAccountNumber(request.accountNumber());
        payment.setAmount(request.amount());
        List<PaymentStatus> savedStatuses = new ArrayList<>();
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.ACTIVE, Currency.AZN));
        when(paymentMapper.toEntity(request)).thenReturn(payment);
        when(paymentRepository.save(payment)).thenAnswer(invocation -> {
            savedStatuses.add(payment.getStatus());
            return payment;
        });
        return savedStatuses;
    }

    private CreatePaymentRequest createRequest(Currency currency) {
        return new CreatePaymentRequest(ACCOUNT_NUMBER, AMOUNT, currency, DESCRIPTION);
    }

    private AccountResponse createAccount(AccountStatus status, Currency currency) {
        return new AccountResponse(ACCOUNT_ID, ACCOUNT_NUMBER, currency, BALANCE, status, USER_ID);
    }

    private PaymentResponse createResponse(PaymentStatus status) {
        return new PaymentResponse(PAYMENT_ID, ACCOUNT_ID, ACCOUNT_NUMBER, AMOUNT, Currency.AZN, DESCRIPTION, status, null);
    }
}
