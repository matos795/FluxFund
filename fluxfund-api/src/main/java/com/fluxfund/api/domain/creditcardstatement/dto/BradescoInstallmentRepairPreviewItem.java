package com.fluxfund.api.domain.creditcardstatement.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;

public record BradescoInstallmentRepairPreviewItem(
        UUID transactionId,
        UUID creditCardStatementId,
        String description,
        LocalDate currentDate,
        LocalDate proposedDate,
        int installmentNumber,
        int installmentCount,
        FinancialTransactionStatus status,
        boolean classified,
        long allocationCount,
        long attachmentCount,
        long receiptCount,
        boolean modified,
        boolean safeToRepair,
        List<String> blockers) {
}
