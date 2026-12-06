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
import com.spring_boot.payment_ms.enums.Role;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.BaseException;
import com.spring_boot.payment_ms.exception.NotFoundException;
import com.spring_boot.payment_ms.mapper.PaymentMapper;
import com.spring_boot.payment_ms.pagination.CursorCodec;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import com.spring_boot.payment_ms.security.AuthUser;
import com.spring_boot.payment_ms.security.jwt.ServiceTokenProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final AccountClient accountClient;
    private final PaymentMapper paymentMapper;
    private final PaginationProperties paginationProperties;
    private final ServiceTokenProvider serviceTokenProvider;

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
        payment.setUserId(account.userId());
        payment.setReference(UUID.randomUUID());
        payment.setStatus(PaymentStatus.PENDING);
        Payment pending = paymentRepository.save(payment);
        log.info("Payment created: id={}, status={}", pending.getId(), PaymentStatus.PENDING);

        return paymentMapper.toResponse(debit(pending));
    }

    public void retryDebit(Payment payment) {
        debit(payment);
    }

    public void claimExpiry(Payment payment) {
        payment.setStatus(PaymentStatus.EXPIRING);

        try {
            paymentRepository.save(payment);
            log.info("Payment status changed: id={}, {} -> {}", payment.getId(), PaymentStatus.PENDING, PaymentStatus.EXPIRING);
        } catch (ObjectOptimisticLockingFailureException ex) {
            log.info("Payment expiry skipped, changed by another process: id={}", payment.getId());
        }
    }

    public void expire(Payment payment) {
        accountClient.reverse(serviceTokenProvider.bearer(), payment.getAccountNumber(), toDebitRequest(payment));

        payment.setStatus(PaymentStatus.EXPIRED);
        paymentRepository.save(payment);
        log.info("Payment status changed: id={}, {} -> {}", payment.getId(), PaymentStatus.EXPIRING, PaymentStatus.EXPIRED);
    }

    private Payment debit(Payment payment) {
        try {
            accountClient.debit(serviceTokenProvider.bearer(), payment.getAccountNumber(), toDebitRequest(payment));
        } catch (BaseException ex) {
            if (isDebitRejected(ex)) {
                return markFailed(payment, ex);
            }
            if (isServiceTokenRejected(ex)) {
                log.error("Payment debit not done, service token rejected by account-ms: id={}, code={}", payment.getId(), ex.getErrorCode().getCode());
            }
            return leavePending(payment, ex);
        } catch (RuntimeException ex) {
            return leavePending(payment, ex);
        }

        return markCompleted(payment);
    }

    private DebitRequest toDebitRequest(Payment payment) {
        return new DebitRequest(payment.getAmount(), payment.getReference().toString());
    }

    private boolean isDebitRejected(BaseException ex) {
        return ex.getStatus() == HttpStatus.BAD_REQUEST || ex.getStatus() == HttpStatus.NOT_FOUND;
    }

    private boolean isServiceTokenRejected(BaseException ex) {
        return ex.getStatus() == HttpStatus.UNAUTHORIZED || ex.getStatus() == HttpStatus.FORBIDDEN;
    }

    private Payment markFailed(Payment payment, BaseException rejection) {
        payment.setStatus(PaymentStatus.FAILED);

        try {
            paymentRepository.save(payment);
        } catch (RuntimeException ex) {
            log.warn("Payment {} save failed after rejected debit: id={}, cause={}", PaymentStatus.FAILED, payment.getId(), ex.getClass().getSimpleName());
            payment.setStatus(PaymentStatus.PENDING);
            return leavePending(payment, ex);
        }

        log.warn("Payment status changed: id={}, {} -> {}", payment.getId(), PaymentStatus.PENDING, PaymentStatus.FAILED);
        throw rejection;
    }

    private Payment markCompleted(Payment payment) {
        payment.setStatus(PaymentStatus.COMPLETED);

        try {
            Payment completed = paymentRepository.save(payment);
            log.info("Payment status changed: id={}, {} -> {}", completed.getId(), PaymentStatus.PENDING, PaymentStatus.COMPLETED);
            return completed;
        } catch (RuntimeException ex) {
            payment.setStatus(PaymentStatus.PENDING);
            return leavePending(payment, ex);
        }
    }

    private Payment leavePending(Payment payment, RuntimeException cause) {
        log.warn("Payment outcome unknown, left {}: id={}, cause={}", PaymentStatus.PENDING, payment.getId(), cause.getClass().getSimpleName());
        return payment;
    }

    @Transactional(readOnly = true)
    public PaymentResponse getById(Long id, AuthUser authUser) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PAYMENT_NOT_FOUND, id));

        if (authUser.role() != Role.ADMIN && !payment.getUserId().equals(authUser.id())) {
            throw new NotFoundException(ErrorCode.PAYMENT_NOT_FOUND, id);
        }

        return paymentMapper.toResponse(payment);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<PaymentResponse> getByAccountNumber(String accountNumber, String cursor, Integer size, AuthUser authUser) {
        int pageSize = paginationProperties.resolveSize(size);
        Limit limit = Limit.of(pageSize + 1);

        List<Payment> payments;
        if (authUser.role() == Role.ADMIN) {
            payments = findAll(accountNumber, cursor, limit);
        } else {
            payments = findOwn(accountNumber, authUser.id(), cursor, limit);
        }

        return CursorPageResponse.of(payments, pageSize, Payment::getId, paymentMapper::toResponse);
    }

    private List<Payment> findAll(String accountNumber, String cursor, Limit limit) {
        if (cursor == null) {
            return paymentRepository.findByAccountNumberOrderByIdDesc(accountNumber, limit);
        }

        return paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(accountNumber, CursorCodec.decode(cursor), limit);
    }

    private List<Payment> findOwn(String accountNumber, Long userId, String cursor, Limit limit) {
        if (cursor == null) {
            return paymentRepository.findByAccountNumberAndUserIdOrderByIdDesc(accountNumber, userId, limit);
        }

        return paymentRepository.findByAccountNumberAndUserIdAndIdLessThanOrderByIdDesc(accountNumber, userId, CursorCodec.decode(cursor), limit);
    }
}
