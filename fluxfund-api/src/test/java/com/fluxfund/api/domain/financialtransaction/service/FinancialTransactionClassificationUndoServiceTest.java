package com.fluxfund.api.domain.financialtransaction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.category.Category;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionClassificationSnapshot;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionClassificationSnapshotRepository;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementPaymentRepository;
import com.fluxfund.api.domain.receipt.repository.ReceiptRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.exception.BusinessException;

@ExtendWith(MockitoExtension.class)
class FinancialTransactionClassificationUndoServiceTest {

    @Mock private FinancialTransactionRepository transactionRepository;
    @Mock private FinancialTransactionClassificationSnapshotRepository snapshotRepository;
    @Mock private AttachmentRepository attachmentRepository;
    @Mock private ReceiptRepository receiptRepository;
    @Mock private CreditCardStatementPaymentRepository paymentRepository;
    @Mock private OrganizationAccessService organizationAccessService;
    @Mock private AuditLogService auditLogService;

    @InjectMocks private FinancialTransactionClassificationUndoService service;

    @Test
    void shouldRestoreImportedTransactionAndRemoveOnlyClassificationData() {
        UUID organizationId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        FinancialTransaction transaction = importedTransaction(transactionId);
        FinancialTransactionClassificationSnapshot snapshot =
                FinancialTransactionClassificationSnapshot.capture(transaction);

        transaction.setType(FinancialTransactionType.INCOME);
        transaction.setCategory(new Category());
        transaction.setDescription("Descrição classificada");
        transaction.setSettlementDate(LocalDate.of(2026, 9, 20));
        transaction.setExpectedAmount(new BigDecimal("125.00"));
        transaction.setSettledAmount(new BigDecimal("125.00"));
        transaction.setClassifiedAt(LocalDateTime.now());

        when(transactionRepository.findByIdAndOrganizationIdForUpdate(transactionId, organizationId))
                .thenReturn(Optional.of(transaction));
        when(snapshotRepository.findByOrganizationIdAndFinancialTransactionId(organizationId, transactionId))
                .thenReturn(Optional.of(snapshot));
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, transactionId))
                .thenReturn(true);

        var response = service.undo(organizationId, transactionId);

        assertThat(response.removedAllocationCount()).isZero();
        assertThat(transaction.getType()).isEqualTo(FinancialTransactionType.EXPENSE);
        assertThat(transaction.getCategory()).isNull();
        assertThat(transaction.getDescription()).isEqualTo("Descrição antes da classificação");
        assertThat(transaction.getSettlementDate()).isEqualTo(LocalDate.of(2026, 8, 20));
        assertThat(transaction.getExpectedAmount()).isEqualByComparingTo("100.00");
        assertThat(transaction.getSettledAmount()).isEqualByComparingTo("100.00");
        assertThat(transaction.getClassifiedAt()).isNull();
        assertThat(transaction.getRawDescription()).isEqualTo("RAW IMPORTADO");
        assertThat(transaction.getExternalId()).isEqualTo("FITID-1");
        assertThat(transaction.getAccount()).isNotNull();
        verify(snapshotRepository).delete(snapshot);
        verify(auditLogService).record(any(), any(), any(), any(), any());
    }

    @Test
    void shouldBlockUndoWhenDocumentsWouldBecomeAmbiguous() {
        UUID organizationId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        FinancialTransaction transaction = importedTransaction(transactionId);
        transaction.setCategory(new Category());
        transaction.setClassifiedAt(LocalDateTime.now());
        FinancialTransactionClassificationSnapshot snapshot =
                FinancialTransactionClassificationSnapshot.capture(importedTransaction(transactionId));

        when(transactionRepository.findByIdAndOrganizationId(transactionId, organizationId))
                .thenReturn(Optional.of(transaction));
        when(transactionRepository.findByIdAndOrganizationIdForUpdate(transactionId, organizationId))
                .thenReturn(Optional.of(transaction));
        when(snapshotRepository.findByOrganizationIdAndFinancialTransactionId(organizationId, transactionId))
                .thenReturn(Optional.of(snapshot));
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, transactionId))
                .thenReturn(true);
        when(attachmentRepository.countByOrganizationIdAndFinancialTransactionId(organizationId, transactionId))
                .thenReturn(1L);

        var check = service.check(organizationId, transactionId);

        assertThat(check.canUndo()).isFalse();
        assertThat(check.blockers()).contains(TransactionClassificationUndoBlocker.ATTACHMENTS);
        assertThatThrownBy(() -> service.undo(organizationId, transactionId))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("cannot be undone");
    }

    private FinancialTransaction importedTransaction(UUID id) {
        FinancialTransaction transaction = new FinancialTransaction();
        transaction.setId(id);
        transaction.setAccount(new Account());
        transaction.setSource(FinancialTransactionSource.OFX);
        transaction.setStatus(FinancialTransactionStatus.SETTLED);
        transaction.setType(FinancialTransactionType.EXPENSE);
        transaction.setDueDate(LocalDate.of(2026, 8, 20));
        transaction.setSettlementDate(LocalDate.of(2026, 8, 20));
        transaction.setExpectedAmount(new BigDecimal("100.00"));
        transaction.setSettledAmount(new BigDecimal("100.00"));
        transaction.setInterestAmount(BigDecimal.ZERO);
        transaction.setDiscountAmount(BigDecimal.ZERO);
        transaction.setDescription("Descrição antes da classificação");
        transaction.setRawDescription("RAW IMPORTADO");
        transaction.setExternalId("FITID-1");
        transaction.setAllocations(new ArrayList<>());
        return transaction;
    }
}
