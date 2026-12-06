package com.spring_boot.payment_ms.service;

import com.spring_boot.payment_ms.client.account.AccountClient;
import com.spring_boot.payment_ms.client.account.dto.AccountResponse;
import com.spring_boot.payment_ms.client.account.dto.DebitRequest;
import com.spring_boot.payment_ms.config.PaginationProperties;
import com.spring_boot.payment_ms.dto.request.CreatePaymentRequest;
import com.spring_boot.payment_ms.dto.response.CursorPageResponse;
import com.spring_boot.payment_ms.dto.response.PaymentResponse;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.AccountStatus;
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.BaseException;
import com.spring_boot.payment_ms.exception.NotFoundException;
import com.spring_boot.payment_ms.exception.PaymentOutcomeUnknownException;
import com.spring_boot.payment_ms.mapper.PaymentMapper;
import com.spring_boot.payment_ms.pagination.CursorCodec;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final AccountClient accountClient;
    private final PaymentMapper paymentMapper;
    private final PaginationProperties paginationProperties;

    public PaymentResponse create(CreatePaymentRequest request) {
        AccountResponse account = accountClient.getByAccountNumber(request.accountNumber());

        if (account.status() != AccountStatus.ACTIVE) {
            throw new BadRequestException(ErrorCode.ACCOUNT_NOT_ACTIVE, account.accountNumber(), account.status());
        }

        if (account.currency() != request.currency()) {
            throw new BadRequestException(ErrorCode.CURRENCY_MISMATCH, account.currency(), request.currency());
        }

        Payment payment = paymentMapper.toEntity(request);
        payment.setAccountId(account.id());
        payment.setStatus(PaymentStatus.PENDING);
        Payment pending = paymentRepository.save(payment);

        try {
            accountClient.debit(request.accountNumber(), new DebitRequest(request.amount()));
        } catch (BaseException ex) {
            if (isDebitNotApplied(ex)) {
                markFailed(pending);
                throw ex;
            }
            throw outcomeUnknown(pending, ex);
        } catch (RuntimeException ex) {
            throw outcomeUnknown(pending, ex);
        }

        Payment completed;
        try {
            pending.setStatus(PaymentStatus.COMPLETED);
            completed = paymentRepository.save(pending);
        } catch (RuntimeException ex) {
            throw outcomeUnknown(pending, ex);
        }
        log.info("Payment completed: id={}", completed.getId());

        return paymentMapper.toResponse(completed);
    }

    private boolean isDebitNotApplied(BaseException ex) {
        return ex.getStatus().is4xxClientError() || ex.getErrorCode() == ErrorCode.ACCOUNT_CIRCUIT_OPEN;
    }

    private void markFailed(Payment payment) {
        payment.setStatus(PaymentStatus.FAILED);
        paymentRepository.save(payment);
        log.warn("Payment failed: id={}", payment.getId());
    }

    private PaymentOutcomeUnknownException outcomeUnknown(Payment payment, RuntimeException cause) {
        log.error("Payment outcome unknown, left PENDING: id={}, cause={}", payment.getId(), cause.getClass().getSimpleName());
        return new PaymentOutcomeUnknownException(payment.getId());
    }

    @Transactional(readOnly = true)
    public PaymentResponse getById(Long id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PAYMENT_NOT_FOUND, id));

        return paymentMapper.toResponse(payment);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<PaymentResponse> getByAccountNumber(String accountNumber, String cursor, Integer size) {
        int pageSize = paginationProperties.resolveSize(size);
        Limit limit = Limit.of(pageSize + 1);

        List<Payment> payments;
        if (cursor == null) {
            payments = paymentRepository.findByAccountNumberOrderByIdDesc(accountNumber, limit);
        } else {
            payments = paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(accountNumber, CursorCodec.decode(cursor), limit);
        }

        return CursorPageResponse.of(payments, pageSize, Payment::getId, paymentMapper::toResponse);
    }
}
