package com.fluxfund.api.domain.creditcardstatement.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.service.CreditCardPaymentReversalType;

public record CreditCardPaymentReversalResponse(
        UUID statementId,
        UUID paymentId,
        UUID paymentTransactionId,
        CreditCardPaymentReversalType type,
        BigDecimal paidAmountAfter,
        BigDecimal outstandingAmountAfter,
        BigDecimal removedAdvanceCreditAmount,
        CreditCardStatementStatus statementStatusAfter) {
}
