package com.fluxfund.api.domain.financialtransaction.dto;

import java.util.List;
import java.util.UUID;

import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.service.TransactionClassificationUndoBlocker;

public record ClassificationUndoCheckResponse(
        UUID transactionId,
        FinancialTransactionSource source,
        String rawDescription,
        String currentDescription,
        int allocationCount,
        long financialCommitmentCount,
        long attachmentCount,
        long receiptCount,
        long creditCardPaymentCount,
        long pairedTransferCount,
        boolean canUndo,
        List<TransactionClassificationUndoBlocker> blockers,
        List<String> willRemove,
        List<String> willPreserve) {
}
