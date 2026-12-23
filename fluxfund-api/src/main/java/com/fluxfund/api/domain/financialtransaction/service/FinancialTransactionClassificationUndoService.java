package com.fluxfund.api.domain.financialtransaction.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementPaymentRepository;
import com.fluxfund.api.domain.creditcardstatement.service.CreditCardStatementCreditService;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.dto.ClassificationUndoCheckResponse;
import com.fluxfund.api.domain.financialtransaction.dto.ClassificationUndoResponse;
import com.fluxfund.api.domain.financialtransaction.dto.BulkClassificationUndoCheckResponse;
import com.fluxfund.api.domain.financialtransaction.dto.BulkClassificationUndoResponse;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionClassificationSnapshotRepository;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.receipt.repository.ReceiptRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.exception.BusinessException;
import com.fluxfund.api.shared.exception.ResourceNotFoundException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FinancialTransactionClassificationUndoService {

    private final FinancialTransactionRepository transactionRepository;
    private final FinancialTransactionClassificationSnapshotRepository snapshotRepository;
    private final AttachmentRepository attachmentRepository;
    private final ReceiptRepository receiptRepository;
    private final CreditCardStatementPaymentRepository paymentRepository;
    private final OrganizationAccessService organizationAccessService;
    private final AuditLogService auditLogService;
    private final CreditCardStatementCreditService creditCardStatementCreditService;

    public ClassificationUndoCheckResponse check(UUID organizationId, UUID transactionId) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        FinancialTransaction transaction = transactionRepository
                .findByIdAndOrganizationId(transactionId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Financial transaction not found"));
        return buildCheck(organizationId, transaction);
    }

    public BulkClassificationUndoCheckResponse checkBulk(
            UUID organizationId,
            List<UUID> transactionIds) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        List<UUID> normalizedIds = normalizeIds(transactionIds);
        List<ClassificationUndoCheckResponse> items = normalizedIds.stream()
                .map(transactionId -> transactionRepository
                        .findByIdAndOrganizationId(transactionId, organizationId)
                        .orElseThrow(() -> new ResourceNotFoundException("Financial transaction not found")))
                .map(transaction -> buildCheck(organizationId, transaction))
                .toList();
        int reversibleCount = (int) items.stream().filter(ClassificationUndoCheckResponse::canUndo).count();
        return new BulkClassificationUndoCheckResponse(
                items.size(), reversibleCount, items.size() - reversibleCount, items);
    }

    @Transactional
    public ClassificationUndoResponse undo(UUID organizationId, UUID transactionId) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        FinancialTransaction transaction = transactionRepository
                .findByIdAndOrganizationIdForUpdate(transactionId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Financial transaction not found"));
        ClassificationUndoCheckResponse check = buildCheck(organizationId, transaction);
        if (!check.canUndo()) {
            throw new BusinessException("Transaction classification cannot be undone. Blockers: " + check.blockers());
        }

        return undoChecked(organizationId, transaction);
    }

    @Transactional
    public BulkClassificationUndoResponse undoBulk(
            UUID organizationId,
            List<UUID> transactionIds) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        List<UUID> normalizedIds = normalizeIds(transactionIds).stream()
                .sorted(Comparator.naturalOrder())
                .toList();
        List<FinancialTransaction> transactions = normalizedIds.stream()
                .map(transactionId -> transactionRepository
                        .findByIdAndOrganizationIdForUpdate(transactionId, organizationId)
                        .orElseThrow(() -> new ResourceNotFoundException("Financial transaction not found")))
                .toList();

        List<ClassificationUndoCheckResponse> checks = transactions.stream()
                .map(transaction -> buildCheck(organizationId, transaction))
                .toList();
        List<ClassificationUndoCheckResponse> blocked = checks.stream()
                .filter(check -> !check.canUndo())
                .toList();
        if (!blocked.isEmpty()) {
            String details = blocked.stream()
                    .map(check -> check.transactionId() + "=" + check.blockers())
                    .reduce((left, right) -> left + "; " + right)
                    .orElse("");
            throw new BusinessException(
                    "No classification was undone because the confirmed set has blockers: " + details);
        }

        List<ClassificationUndoResponse> results = transactions.stream()
                .map(transaction -> undoChecked(organizationId, transaction))
                .toList();
        int removedAllocationCount = results.stream()
                .mapToInt(ClassificationUndoResponse::removedAllocationCount)
                .sum();
        return new BulkClassificationUndoResponse(
                results.size(), removedAllocationCount, normalizedIds);
    }

    private ClassificationUndoResponse undoChecked(
            UUID organizationId,
            FinancialTransaction transaction) {
        UUID transactionId = transaction.getId();
        var snapshot = snapshotRepository
                .findByOrganizationIdAndFinancialTransactionId(organizationId, transactionId)
                .orElseThrow(() -> new BusinessException("Original classification state is unavailable"));
        int removedAllocations = transaction.getAllocations().size();
        transaction.getAllocations().clear();
        snapshot.restore(transaction);
        transactionRepository.saveAndFlush(transaction);
        snapshotRepository.delete(snapshot);

        if (transaction.getCreditCardStatement() != null) {
            creditCardStatementCreditService.recalculateCreditState(
                    organizationId, transaction.getCreditCardStatement());
        }

        auditLogService.record(
                organizationId,
                AuditEntityType.FINANCIAL_TRANSACTION,
                transactionId,
                AuditAction.UNDO_CLASSIFICATION,
                "Financial transaction classification undone; removedAllocations=" + removedAllocations);
        return new ClassificationUndoResponse(transactionId, removedAllocations);
    }

    private List<UUID> normalizeIds(List<UUID> transactionIds) {
        if (transactionIds == null || transactionIds.isEmpty()) {
            throw new BusinessException("Select at least one transaction");
        }
        if (transactionIds.size() > 50) {
            throw new BusinessException("You can undo at most 50 classifications at once");
        }
        if (transactionIds.stream().anyMatch(id -> id == null)) {
            throw new BusinessException("Transaction identifiers cannot be null");
        }
        LinkedHashSet<UUID> distinctIds = new LinkedHashSet<>(transactionIds);
        if (distinctIds.size() != transactionIds.size()) {
            throw new BusinessException("The same transaction cannot be selected more than once");
        }
        return List.copyOf(distinctIds);
    }

    private ClassificationUndoCheckResponse buildCheck(UUID organizationId, FinancialTransaction transaction) {
        UUID transactionId = transaction.getId();
        int allocationCount = transaction.getAllocations() == null ? 0 : transaction.getAllocations().size();
        long commitmentCount = transaction.getAllocations() == null ? 0 : transaction.getAllocations().stream()
                .filter(allocation -> allocation.getFinancialCommitment() != null)
                .count();
        long attachmentCount = attachmentRepository
                .countByOrganizationIdAndFinancialTransactionId(organizationId, transactionId);
        long receiptCount = receiptRepository
                .countByOrganizationIdAndFinancialTransactionId(organizationId, transactionId);
        long paymentCount = paymentRepository
                .countByOrganizationIdAndPaymentTransactionId(organizationId, transactionId);
        long pairedTransferCount = transaction.getTransferGroupId() == null ? 0
                : Math.max(0, transactionRepository.countByOrganizationIdAndTransferGroupId(
                        organizationId, transaction.getTransferGroupId()) - 1);

        List<TransactionClassificationUndoBlocker> blockers = new ArrayList<>();
        if (transaction.getSource() == FinancialTransactionSource.MANUAL) {
            blockers.add(TransactionClassificationUndoBlocker.NOT_IMPORTED);
        }
        if (transaction.isTechnicalMovement()) {
            blockers.add(TransactionClassificationUndoBlocker.TECHNICAL_MOVEMENT);
        }
        boolean classified = transaction.getCategory() != null
                || transaction.getClassifiedAt() != null
                || allocationCount > 0
                || transaction.getType() == FinancialTransactionType.TRANSFER;
        if (!classified) blockers.add(TransactionClassificationUndoBlocker.NOT_CLASSIFIED);
        boolean hasSnapshot = snapshotRepository
                .existsByOrganizationIdAndFinancialTransactionId(organizationId, transactionId);
        if (!hasSnapshot) blockers.add(TransactionClassificationUndoBlocker.ORIGINAL_STATE_UNAVAILABLE);
        if (attachmentCount > 0) blockers.add(TransactionClassificationUndoBlocker.ATTACHMENTS);
        if (receiptCount > 0) blockers.add(TransactionClassificationUndoBlocker.RECEIPTS);
        if (paymentCount > 0) blockers.add(TransactionClassificationUndoBlocker.CREDIT_CARD_PAYMENT);
        if (pairedTransferCount > 0) blockers.add(TransactionClassificationUndoBlocker.PAIRED_TRANSFER);
        if (transaction.getCreditCardStatement() != null
                && (transaction.getCreditCardStatement().getStatus() == CreditCardStatementStatus.PAID
                        || transaction.getCreditCardStatement().getStatus() == CreditCardStatementStatus.CANCELED)) {
            blockers.add(TransactionClassificationUndoBlocker.CREDIT_CARD_STATEMENT_LOCKED);
        }

        List<String> willRemove = new ArrayList<>(List.of(
                "categoria e descrição classificadas",
                "política e observações documentais",
                "dados de transferência derivados"));
        if (allocationCount > 0) willRemove.add(allocationCount + " alocação(ões), partes e compromissos vinculados");
        List<String> willPreserve = List.of(
                "transação importada",
                "descrição bruta e identificador externo",
                "conta e origem",
                "datas e valores originais do snapshot");

        return new ClassificationUndoCheckResponse(
                transactionId, transaction.getSource(), transaction.getRawDescription(), transaction.getDescription(),
                allocationCount, commitmentCount, attachmentCount, receiptCount, paymentCount,
                pairedTransferCount, blockers.isEmpty(), List.copyOf(blockers),
                List.copyOf(willRemove), willPreserve);
    }
}
