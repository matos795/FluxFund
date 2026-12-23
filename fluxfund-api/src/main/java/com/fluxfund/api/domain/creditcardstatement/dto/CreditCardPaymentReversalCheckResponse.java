package com.fluxfund.api.domain.creditcardstatement.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fluxfund.api.domain.creditcardstatement.service.CreditCardPaymentReversalBlocker;
import com.fluxfund.api.domain.creditcardstatement.service.CreditCardPaymentReversalType;

public record CreditCardPaymentReversalCheckResponse(
        UUID statementId,
        UUID paymentId,
        UUID paymentTransactionId,
        CreditCardPaymentReversalType type,
        BigDecimal paymentAmount,
        BigDecimal appliedAmount,
        BigDecimal advanceCreditAmount,
        BigDecimal projectedPaidAmount,
        BigDecimal projectedOutstandingAmount,
        long attachmentCount,
        long receiptCount,
        boolean canReverse,
        List<CreditCardPaymentReversalBlocker> blockers,
        List<String> willReverse,
        List<String> willPreserve,
        String expectedResult) {
}
