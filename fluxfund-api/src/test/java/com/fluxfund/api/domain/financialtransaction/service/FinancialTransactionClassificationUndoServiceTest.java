package com.fluxfund.api.domain.financialtransaction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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
        when(transactionRepository.findByIdAndOrganizationId(transactionId, organizationId))
                .thenReturn(Optional.of(transaction));
        when(transactionRepository.findByIdAndOrganizationIdForUpdate(transactionId, organizationId))
                .thenReturn(Optional.of(transaction));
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

    @Test
    void shouldPreviewEachTransactionAndKeepBlockedItemsExplicit() {
        UUID organizationId = UUID.randomUUID();
        UUID reversibleId = UUID.randomUUID();
        UUID blockedId = UUID.randomUUID();
        FinancialTransaction reversible = classifiedTransaction(reversibleId);
        FinancialTransaction blocked = classifiedTransaction(blockedId);

        when(transactionRepository.findByIdAndOrganizationId(reversibleId, organizationId))
                .thenReturn(Optional.of(reversible));
        when(transactionRepository.findByIdAndOrganizationId(blockedId, organizationId))
                .thenReturn(Optional.of(blocked));
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, reversibleId))
                .thenReturn(true);
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, blockedId))
                .thenReturn(true);
        when(receiptRepository.countByOrganizationIdAndFinancialTransactionId(any(), any()))
                .thenAnswer(invocation -> blockedId.equals(invocation.getArgument(1)) ? 1L : 0L);

        var preview = service.checkBulk(organizationId, List.of(reversibleId, blockedId));

        assertThat(preview.requestedCount()).isEqualTo(2);
        assertThat(preview.reversibleCount()).isEqualTo(1);
        assertThat(preview.blockedCount()).isEqualTo(1);
        assertThat(preview.items()).extracting(item -> item.transactionId())
                .containsExactly(reversibleId, blockedId);
        assertThat(preview.items().get(1).blockers())
                .contains(TransactionClassificationUndoBlocker.RECEIPTS);
    }

    @Test
    void shouldUndoBulkAtomicallyWhenEveryConfirmedTransactionIsStillReversible() {
        UUID organizationId = UUID.randomUUID();
        UUID firstId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID secondId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        FinancialTransaction first = classifiedTransaction(firstId);
        FinancialTransaction second = classifiedTransaction(secondId);
        var firstSnapshot = FinancialTransactionClassificationSnapshot.capture(importedTransaction(firstId));
        var secondSnapshot = FinancialTransactionClassificationSnapshot.capture(importedTransaction(secondId));

        when(transactionRepository.findByIdAndOrganizationIdForUpdate(firstId, organizationId))
                .thenReturn(Optional.of(first));
        when(transactionRepository.findByIdAndOrganizationIdForUpdate(secondId, organizationId))
                .thenReturn(Optional.of(second));
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, firstId))
                .thenReturn(true);
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, secondId))
                .thenReturn(true);
        when(snapshotRepository.findByOrganizationIdAndFinancialTransactionId(organizationId, firstId))
                .thenReturn(Optional.of(firstSnapshot));
        when(snapshotRepository.findByOrganizationIdAndFinancialTransactionId(organizationId, secondId))
                .thenReturn(Optional.of(secondSnapshot));

        var result = service.undoBulk(organizationId, List.of(secondId, firstId));

        assertThat(result.undoneCount()).isEqualTo(2);
        assertThat(result.transactionIds()).containsExactly(firstId, secondId);
        assertThat(first.getClassifiedAt()).isNull();
        assertThat(second.getClassifiedAt()).isNull();
        verify(snapshotRepository).delete(firstSnapshot);
        verify(snapshotRepository).delete(secondSnapshot);
    }

    @Test
    void shouldNotChangeAnyTransactionWhenOneBulkItemBecameBlocked() {
        UUID organizationId = UUID.randomUUID();
        UUID firstId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID blockedId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        FinancialTransaction first = classifiedTransaction(firstId);
        FinancialTransaction blocked = classifiedTransaction(blockedId);

        when(transactionRepository.findByIdAndOrganizationIdForUpdate(firstId, organizationId))
                .thenReturn(Optional.of(first));
        when(transactionRepository.findByIdAndOrganizationIdForUpdate(blockedId, organizationId))
                .thenReturn(Optional.of(blocked));
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, firstId))
                .thenReturn(true);
        when(snapshotRepository.existsByOrganizationIdAndFinancialTransactionId(organizationId, blockedId))
                .thenReturn(true);
        when(attachmentRepository.countByOrganizationIdAndFinancialTransactionId(any(), any()))
                .thenAnswer(invocation -> blockedId.equals(invocation.getArgument(1)) ? 1L : 0L);

        assertThatThrownBy(() -> service.undoBulk(organizationId, List.of(firstId, blockedId)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining(blockedId.toString());

        verify(transactionRepository, never()).saveAndFlush(any());
        verify(snapshotRepository, never()).delete(any());
        assertThat(first.getClassifiedAt()).isNotNull();
    }

    private FinancialTransaction classifiedTransaction(UUID id) {
        FinancialTransaction transaction = importedTransaction(id);
        transaction.setCategory(new Category());
        transaction.setClassifiedAt(LocalDateTime.now());
        return transaction;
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
