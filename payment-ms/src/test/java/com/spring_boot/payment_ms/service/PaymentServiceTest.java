package com.spring_boot.payment_ms.service;

import com.spring_boot.payment_ms.client.AccountClient;
import com.spring_boot.payment_ms.client.AccountDto;
import com.spring_boot.payment_ms.client.DebitRequest;
import com.spring_boot.payment_ms.config.PaginationProperties;
import com.spring_boot.payment_ms.dto.request.CreatePaymentRequest;
import com.spring_boot.payment_ms.dto.response.CursorPageResponse;
import com.spring_boot.payment_ms.dto.response.PaymentResponse;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.NotFoundException;
import com.spring_boot.payment_ms.mapper.PaymentMapper;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Spy;
import org.springframework.data.domain.Limit;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.BALANCE;
import static com.spring_boot.payment_ms.TestData.DESCRIPTION;
import static com.spring_boot.payment_ms.TestData.PAYMENT_ID;
import static com.spring_boot.payment_ms.TestData.REMOTE_MESSAGE;
import static com.spring_boot.payment_ms.TestData.UNKNOWN_PAYMENT_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    private static final int DEFAULT_SIZE = 2;
    private static final int MAX_SIZE = 3;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private AccountClient accountClient;

    @Mock
    private PaymentMapper paymentMapper;

    @Spy
    private PaginationProperties paginationProperties = new PaginationProperties(DEFAULT_SIZE, MAX_SIZE);

    @InjectMocks
    private PaymentService paymentService;

    @Test
    void create_activeAccountAndDebitOk_savesPendingThenCompleted() {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = new Payment();
        PaymentResponse response = createResponse(PaymentStatus.COMPLETED);
        List<PaymentStatus> savedStatuses = new ArrayList<>();
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.ACTIVE, Currency.AZN));
        when(paymentMapper.toEntity(request)).thenReturn(payment);
        when(paymentRepository.save(payment)).thenAnswer(invocation -> {
            savedStatuses.add(payment.getStatus());
            return payment;
        });
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.create(request);

        assertThat(result).isEqualTo(response);
        assertThat(payment.getAccountId()).isEqualTo(ACCOUNT_ID);
        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING, PaymentStatus.COMPLETED);
        verify(accountClient).debit(ACCOUNT_NUMBER, new DebitRequest(request.amount()));
    }

    @Test
    void create_debitFails_savesFailedAndRethrows() {
        CreatePaymentRequest request = createRequest(Currency.AZN);
        Payment payment = new Payment();
        List<PaymentStatus> savedStatuses = new ArrayList<>();
        BadRequestException debitError = new BadRequestException(REMOTE_MESSAGE);
        when(accountClient.getByAccountNumber(ACCOUNT_NUMBER)).thenReturn(createAccount(AccountStatus.ACTIVE, Currency.AZN));
        when(paymentMapper.toEntity(request)).thenReturn(payment);
        when(paymentRepository.save(payment)).thenAnswer(invocation -> {
            savedStatuses.add(payment.getStatus());
            return payment;
        });
        when(accountClient.debit(ACCOUNT_NUMBER, new DebitRequest(request.amount()))).thenThrow(debitError);

        assertThatThrownBy(() -> paymentService.create(request)).isSameAs(debitError);

        assertThat(savedStatuses).containsExactly(PaymentStatus.PENDING, PaymentStatus.FAILED);
        verify(paymentMapper, never()).toResponse(any());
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
        verify(accountClient, never()).debit(any(), any());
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
        verify(accountClient, never()).debit(any(), any());
    }

    @Test
    void getById_found_returnsPayment() {
        Payment payment = new Payment();
        PaymentResponse response = createResponse(PaymentStatus.COMPLETED);
        when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(payment));
        when(paymentMapper.toResponse(payment)).thenReturn(response);

        PaymentResponse result = paymentService.getById(PAYMENT_ID);

        assertThat(result).isEqualTo(response);
    }

    @Test
    void getById_notFound_throwsNotFound() {
        when(paymentRepository.findById(UNKNOWN_PAYMENT_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getById(UNKNOWN_PAYMENT_ID))
                .isInstanceOf(NotFoundException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.PAYMENT_NOT_FOUND);
    }

    @Test
    void getByAccountNumber_noCursor_returnsFirstPageWithDefaultSize() {
        when(paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(DEFAULT_SIZE + 1)))
                .thenReturn(List.of(payment(14L), payment(8L), payment(2L)));
        when(paymentMapper.toResponse(any())).thenReturn(createResponse(PaymentStatus.COMPLETED));

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, null, null);

        assertThat(result.content()).hasSize(DEFAULT_SIZE);
        assertThat(result.hasNext()).isTrue();
        assertThat(result.nextCursor()).isEqualTo(PaymentService.encodeCursor(8L));
    }

    @Test
    void getByAccountNumber_withCursor_returnsNextPage() {
        when(paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, 14L, Limit.of(DEFAULT_SIZE + 1)))
                .thenReturn(List.of(payment(8L), payment(2L), payment(1L)));
        when(paymentMapper.toResponse(any())).thenReturn(createResponse(PaymentStatus.COMPLETED));

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, PaymentService.encodeCursor(14L), null);

        assertThat(result.content()).hasSize(DEFAULT_SIZE);
        assertThat(result.hasNext()).isTrue();
        assertThat(result.nextCursor()).isEqualTo(PaymentService.encodeCursor(2L));
    }

    @Test
    void getByAccountNumber_lastPage_returnsNoNextCursor() {
        when(paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(ACCOUNT_NUMBER, 2L, Limit.of(DEFAULT_SIZE + 1)))
                .thenReturn(List.of(payment(1L)));
        when(paymentMapper.toResponse(any())).thenReturn(createResponse(PaymentStatus.COMPLETED));

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, PaymentService.encodeCursor(2L), null);

        assertThat(result.content()).hasSize(1);
        assertThat(result.hasNext()).isFalse();
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    void getByAccountNumber_noPayments_returnsEmptyPage() {
        when(paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(DEFAULT_SIZE + 1))).thenReturn(List.of());

        CursorPageResponse<PaymentResponse> result = paymentService.getByAccountNumber(ACCOUNT_NUMBER, null, null);

        assertThat(result.content()).isEmpty();
        assertThat(result.hasNext()).isFalse();
        assertThat(result.nextCursor()).isNull();
    }

    @Test
    void getByAccountNumber_sizeAboveMax_isClampedToMax() {
        when(paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(MAX_SIZE + 1))).thenReturn(List.of());

        paymentService.getByAccountNumber(ACCOUNT_NUMBER, null, MAX_SIZE * 10);

        verify(paymentRepository).findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(MAX_SIZE + 1));
    }

    @Test
    void getByAccountNumber_sizeUnderMax_usesGivenSize() {
        when(paymentRepository.findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(2))).thenReturn(List.of());

        paymentService.getByAccountNumber(ACCOUNT_NUMBER, null, 1);

        verify(paymentRepository).findByAccountNumberOrderByIdDesc(ACCOUNT_NUMBER, Limit.of(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not base64!", "YWJj", "MA", "LTU"})
    void getByAccountNumber_invalidCursor_throwsBadRequest(String cursor) {
        assertThatThrownBy(() -> paymentService.getByAccountNumber(ACCOUNT_NUMBER, cursor, null))
                .isInstanceOf(BadRequestException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_CURSOR);

        verifyNoInteractions(paymentRepository);
    }

    @Test
    void encodeCursor_decodeCursor_returnsSameId() {
        String cursor = PaymentService.encodeCursor(PAYMENT_ID);

        Long id = PaymentService.decodeCursor(cursor);

        assertThat(id).isEqualTo(PAYMENT_ID);
        assertThat(cursor).isEqualTo(Base64.getUrlEncoder().withoutPadding().encodeToString(String.valueOf(PAYMENT_ID).getBytes(StandardCharsets.UTF_8)));
    }

    private Payment payment(Long id) {
        Payment payment = new Payment();
        ReflectionTestUtils.setField(payment, "id", id);
        return payment;
    }

    private CreatePaymentRequest createRequest(Currency currency) {
        return new CreatePaymentRequest(ACCOUNT_NUMBER, AMOUNT, currency, DESCRIPTION);
    }

    private AccountDto createAccount(AccountStatus status, Currency currency) {
        return new AccountDto(ACCOUNT_ID, ACCOUNT_NUMBER, currency, BALANCE, status);
    }

    private PaymentResponse createResponse(PaymentStatus status) {
        return new PaymentResponse(PAYMENT_ID, ACCOUNT_ID, ACCOUNT_NUMBER, AMOUNT, Currency.AZN, DESCRIPTION, status, null);
    }
}
