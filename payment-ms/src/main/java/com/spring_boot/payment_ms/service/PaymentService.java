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
import com.spring_boot.payment_ms.enums.ErrorCode;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import com.spring_boot.payment_ms.exception.BadRequestException;
import com.spring_boot.payment_ms.exception.NotFoundException;
import com.spring_boot.payment_ms.mapper.PaymentMapper;
import com.spring_boot.payment_ms.repository.PaymentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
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
        AccountDto account = accountClient.getByAccountNumber(request.accountNumber());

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
        } catch (RuntimeException ex) {
            pending.setStatus(PaymentStatus.FAILED);
            paymentRepository.save(pending);
            log.warn("Payment failed: id={}, accountNumber={}", pending.getId(), pending.getAccountNumber());
            throw ex;
        }

        pending.setStatus(PaymentStatus.COMPLETED);
        Payment completed = paymentRepository.save(pending);
        log.info("Payment completed: id={}, accountNumber={}, amount={}", completed.getId(), completed.getAccountNumber(), completed.getAmount());

        return paymentMapper.toResponse(completed);
    }

    @Transactional(readOnly = true)
    public PaymentResponse getById(Long id) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(ErrorCode.PAYMENT_NOT_FOUND, id));

        return paymentMapper.toResponse(payment);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<PaymentResponse> getByAccountNumber(String accountNumber, String cursor, Integer size) {
        int pageSize = pageSize(size);
        Limit limit = Limit.of(pageSize + 1);

        List<Payment> payments;
        if (cursor == null) {
            payments = paymentRepository.findByAccountNumberOrderByIdDesc(accountNumber, limit);
        } else {
            payments = paymentRepository.findByAccountNumberAndIdLessThanOrderByIdDesc(accountNumber, decodeCursor(cursor), limit);
        }

        boolean hasNext = payments.size() > pageSize;
        if (hasNext) {
            payments = payments.subList(0, pageSize);
        }

        String nextCursor = null;
        if (hasNext) {
            nextCursor = encodeCursor(payments.get(payments.size() - 1).getId());
        }

        List<PaymentResponse> content = payments.stream().map(paymentMapper::toResponse).toList();

        return new CursorPageResponse<>(content, nextCursor, hasNext);
    }

    static String encodeCursor(Long id) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(String.valueOf(id).getBytes(StandardCharsets.UTF_8));
    }

    static Long decodeCursor(String cursor) {
        Long id;

        try {
            id = Long.valueOf(new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(ErrorCode.INVALID_CURSOR);
        }

        if (id <= 0) {
            throw new BadRequestException(ErrorCode.INVALID_CURSOR);
        }

        return id;
    }

    private int pageSize(Integer size) {
        if (size == null) {
            return paginationProperties.defaultSize();
        }

        return Math.min(size, paginationProperties.maxSize());
    }
}
