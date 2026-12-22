package com.fluxfund.api.domain.importbatch.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementPaymentRepository;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.importbatch.ImportBatch;
import com.fluxfund.api.domain.importbatch.ImportBatchSourceType;
import com.fluxfund.api.domain.importbatch.ImportBatchStatus;
import com.fluxfund.api.domain.importbatch.ImportBatchUndoBlocker;
import com.fluxfund.api.domain.importbatch.repository.ImportBatchRepository;
import com.fluxfund.api.domain.receipt.repository.ReceiptRepository;
import com.fluxfund.api.domain.transactionallocation.repository.TransactionAllocationRepository;
import com.fluxfund.api.security.OrganizationAccessService;

@ExtendWith(MockitoExtension.class)
class ImportBatchServiceTest {
    @Mock ImportBatchRepository importBatchRepository;
    @Mock OrganizationAccessService organizationAccessService;
    @Mock FinancialTransactionRepository financialTransactionRepository;
    @Mock TransactionAllocationRepository transactionAllocationRepository;
    @Mock AttachmentRepository attachmentRepository;
    @Mock ReceiptRepository receiptRepository;
    @Mock CreditCardStatementPaymentRepository creditCardStatementPaymentRepository;
    @Mock AuditLogService auditLogService;
    @InjectMocks ImportBatchService service;

    @Test
    void shouldAllowIntrinsicStatementLinksOnlyForCreditCardXlsxBatch() {
        UUID organizationId = UUID.randomUUID();
        UUID batchId = UUID.randomUUID();
        ImportBatch batch = new ImportBatch();
        batch.setId(batchId);
        batch.setStatus(ImportBatchStatus.ACTIVE);
        batch.setSourceType(ImportBatchSourceType.CREDIT_CARD_XLSX);
        batch.setImportedCount(1);
        when(importBatchRepository.findByIdAndOrganizationId(batchId, organizationId))
                .thenReturn(Optional.of(batch));
        when(financialTransactionRepository.countByOrganizationIdAndImportBatchId(organizationId, batchId))
                .thenReturn(1L);
        when(financialTransactionRepository.countCreditCardStatementLinksByImportBatch(organizationId, batchId))
                .thenReturn(1L);

        var xlsxCheck = service.checkUndo(organizationId, batchId);
        assertThat(xlsxCheck.canUndo()).isTrue();

        batch.setSourceType(ImportBatchSourceType.OFX);
        var ofxCheck = service.checkUndo(organizationId, batchId);
        assertThat(ofxCheck.canUndo()).isFalse();
        assertThat(ofxCheck.blockers()).contains(ImportBatchUndoBlocker.CREDIT_CARD_STATEMENT_LINKS);
    }
}
