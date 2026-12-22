package com.fluxfund.api.domain.creditcardstatement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.dto.BradescoInstallmentRepairRequest;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.receipt.repository.ReceiptRepository;
import com.fluxfund.api.domain.transactionallocation.repository.TransactionAllocationRepository;
import com.fluxfund.api.security.OrganizationAccessService;

@ExtendWith(MockitoExtension.class)
class BradescoInstallmentRepairServiceTest {

    @Mock FinancialTransactionRepository transactionRepository;
    @Mock TransactionAllocationRepository allocationRepository;
    @Mock AttachmentRepository attachmentRepository;
    @Mock ReceiptRepository receiptRepository;
    @Mock OrganizationAccessService organizationAccessService;
    @Mock AuditLogService auditLogService;
    @InjectMocks BradescoInstallmentRepairService service;

    @Test
    void shouldPreviewAndRepairOnlySafeUnambiguousCandidate() {
        UUID organizationId = UUID.randomUUID();
        FinancialTransaction transaction = candidate();
        when(transactionRepository.findBradescoInstallmentRepairCandidates(organizationId))
                .thenReturn(List.of(transaction));

        var preview = service.preview(organizationId);

        assertThat(preview).hasSize(1);
        assertThat(preview.get(0).proposedDate()).isEqualTo(LocalDate.of(2026, 8, 20));
        assertThat(preview.get(0).safeToRepair()).isTrue();

        when(transactionRepository.findBradescoRepairCandidatesForUpdate(
                organizationId, List.of(transaction.getId()))).thenReturn(List.of(transaction));
        var result = service.execute(organizationId,
                new BradescoInstallmentRepairRequest(List.of(transaction.getId())));

        assertThat(result.repairedCount()).isEqualTo(1);
        assertThat(transaction.getOriginalPurchaseDate()).isEqualTo(LocalDate.of(2025, 9, 20));
        assertThat(transaction.getPurchaseDate()).isEqualTo(LocalDate.of(2026, 8, 20));
        assertThat(transaction.getSettlementDate()).isEqualTo(LocalDate.of(2026, 8, 20));
        assertThat(transaction.getInstallmentNumber()).isEqualTo(12);
    }

    @Test
    void shouldBlockTreatedHistoryAndBeIdempotent() {
        UUID organizationId = UUID.randomUUID();
        FinancialTransaction transaction = candidate();
        when(transactionRepository.findBradescoRepairCandidatesForUpdate(
                organizationId, List.of(transaction.getId()))).thenReturn(List.of(transaction));
        when(allocationRepository.countByOrganizationIdAndFinancialTransactionId(
                organizationId, transaction.getId())).thenReturn(1L);

        var blocked = service.execute(organizationId,
                new BradescoInstallmentRepairRequest(List.of(transaction.getId())));
        assertThat(blocked.repairedCount()).isZero();
        assertThat(blocked.skippedCount()).isEqualTo(1);
        verify(transactionRepository, never()).save(any());

        transaction.setOriginalPurchaseDate(transaction.getPurchaseDate());
        var repeated = service.execute(organizationId,
                new BradescoInstallmentRepairRequest(List.of(transaction.getId())));
        assertThat(repeated.repairedCount()).isZero();
        assertThat(repeated.skippedCount()).isEqualTo(1);
    }

    private FinancialTransaction candidate() {
        FinancialTransaction transaction = new FinancialTransaction();
        transaction.setId(UUID.randomUUID());
        transaction.setSource(FinancialTransactionSource.CREDIT_CARD);
        transaction.setExternalId("BRADESCO_CARD_XLSX:test");
        transaction.setRawDescription("LOJA Parcela 12 de 12");
        transaction.setPurchaseDate(LocalDate.of(2025, 9, 20));
        transaction.setSettlementDate(LocalDate.of(2025, 9, 20));
        transaction.setStatus(FinancialTransactionStatus.SETTLED);
        CreditCardStatement statement = new CreditCardStatement();
        statement.setId(UUID.randomUUID());
        transaction.setCreditCardStatement(statement);
        return transaction;
    }
}
