package com.spring_boot.payment_ms.mapper;

import com.spring_boot.payment_ms.dto.request.CreatePaymentRequest;
import com.spring_boot.payment_ms.dto.response.PaymentResponse;
import com.spring_boot.payment_ms.entity.Payment;
import com.spring_boot.payment_ms.enums.Currency;
import com.spring_boot.payment_ms.enums.PaymentStatus;
import org.junit.jupiter.api.Test;

import static com.spring_boot.payment_ms.TestData.ACCOUNT_ID;
import static com.spring_boot.payment_ms.TestData.ACCOUNT_NUMBER;
import static com.spring_boot.payment_ms.TestData.AMOUNT;
import static com.spring_boot.payment_ms.TestData.DESCRIPTION;
import static org.assertj.core.api.Assertions.assertThat;

class PaymentMapperTest {

    private final PaymentMapper mapper = new PaymentMapperImpl();

    @Test
    void toEntity_request_copiesFieldsWithoutIdStatusOwnerAndReference() {
        CreatePaymentRequest request = new CreatePaymentRequest(ACCOUNT_NUMBER, AMOUNT, Currency.AZN, DESCRIPTION);

        Payment result = mapper.toEntity(request);

        assertThat(result.getAccountNumber()).isEqualTo(ACCOUNT_NUMBER);
        assertThat(result.getAmount()).isEqualByComparingTo(AMOUNT);
        assertThat(result.getCurrency()).isEqualTo(Currency.AZN);
        assertThat(result.getDescription()).isEqualTo(DESCRIPTION);
        assertThat(result.getId()).isNull();
        assertThat(result.getAccountId()).isNull();
        assertThat(result.getStatus()).isNull();
        assertThat(result.getUserId()).isNull();
        assertThat(result.getReference()).isNull();
    }

    @Test
    void toEntity_null_returnsNull() {
        assertThat(mapper.toEntity(null)).isNull();
    }

    @Test
    void toResponse_payment_copiesFields() {
        Payment payment = new Payment();
        payment.setAccountId(ACCOUNT_ID);
        payment.setAccountNumber(ACCOUNT_NUMBER);
        payment.setAmount(AMOUNT);
        payment.setCurrency(Currency.AZN);
        payment.setDescription(DESCRIPTION);
        payment.setStatus(PaymentStatus.COMPLETED);

        PaymentResponse result = mapper.toResponse(payment);

        assertThat(result.accountId()).isEqualTo(ACCOUNT_ID);
        assertThat(result.accountNumber()).isEqualTo(ACCOUNT_NUMBER);
        assertThat(result.amount()).isEqualByComparingTo(AMOUNT);
        assertThat(result.currency()).isEqualTo(Currency.AZN);
        assertThat(result.description()).isEqualTo(DESCRIPTION);
        assertThat(result.status()).isEqualTo(PaymentStatus.COMPLETED);
    }

    @Test
    void toResponse_null_returnsNull() {
        assertThat(mapper.toResponse(null)).isNull();
    }
}
