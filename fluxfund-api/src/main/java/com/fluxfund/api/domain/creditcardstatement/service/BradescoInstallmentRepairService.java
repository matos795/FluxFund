package com.fluxfund.api.domain.creditcardstatement.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.creditcardstatement.dto.BradescoInstallmentRepairPreviewItem;
import com.fluxfund.api.domain.creditcardstatement.dto.BradescoInstallmentRepairRequest;
import com.fluxfund.api.domain.creditcardstatement.dto.BradescoInstallmentRepairResponse;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.receipt.repository.ReceiptRepository;
import com.fluxfund.api.domain.transactionallocation.repository.TransactionAllocationRepository;
import com.fluxfund.api.security.OrganizationAccessService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BradescoInstallmentRepairService {

    private static final Pattern INSTALLMENT_PATTERN = Pattern.compile(
            "(?iu)\\bParcela\\s+(\\d+)\\s+de\\s+(\\d+)\\b");

    private final FinancialTransactionRepository transactionRepository;
    private final TransactionAllocationRepository allocationRepository;
    private final AttachmentRepository attachmentRepository;
    private final ReceiptRepository receiptRepository;
    private final OrganizationAccessService organizationAccessService;
    private final AuditLogService auditLogService;

    public List<BradescoInstallmentRepairPreviewItem> preview(UUID organizationId) {
        organizationAccessService.requireAdminAccess(organizationId);
        return transactionRepository.findBradescoInstallmentRepairCandidates(organizationId).stream()
                .map(transaction -> toPreview(organizationId, transaction))
                .filter(item -> item != null)
                .toList();
    }

    @Transactional
    public BradescoInstallmentRepairResponse execute(
            UUID organizationId,
            BradescoInstallmentRepairRequest request) {
        organizationAccessService.requireAdminAccess(organizationId);
        List<FinancialTransaction> transactions = transactionRepository
                .findBradescoRepairCandidatesForUpdate(organizationId, request.transactionIds());
        List<UUID> repaired = new ArrayList<>();
        List<UUID> skipped = new ArrayList<>();

        for (UUID requestedId : request.transactionIds()) {
            FinancialTransaction transaction = transactions.stream()
                    .filter(item -> item.getId().equals(requestedId))
                    .findFirst().orElse(null);
            if (transaction == null || transaction.getOriginalPurchaseDate() != null) {
                skipped.add(requestedId);
                continue;
            }
            BradescoInstallmentRepairPreviewItem preview = toPreview(organizationId, transaction);
            if (preview == null || !preview.safeToRepair()) {
                skipped.add(requestedId);
                continue;
            }

            LocalDate originalDate = transaction.getPurchaseDate();
            transaction.setOriginalPurchaseDate(originalDate);
            transaction.setPurchaseDate(preview.proposedDate());
            transaction.setSettlementDate(preview.proposedDate());
            transaction.setInstallmentNumber(preview.installmentNumber());
            transaction.setInstallmentCount(preview.installmentCount());
            transactionRepository.save(transaction);
            auditLogService.record(
                    organizationId, AuditEntityType.FINANCIAL_TRANSACTION, transaction.getId(),
                    AuditAction.REPAIR_BRADESCO_INSTALLMENT_DATE,
                    "Bradesco installment date repaired: original=%s, effective=%s, installment=%d/%d"
                            .formatted(originalDate, preview.proposedDate(),
                                    preview.installmentNumber(), preview.installmentCount()));
            repaired.add(requestedId);
        }

        return new BradescoInstallmentRepairResponse(
                repaired.size(), skipped.size(), List.copyOf(repaired), List.copyOf(skipped));
    }

    private BradescoInstallmentRepairPreviewItem toPreview(
            UUID organizationId,
            FinancialTransaction transaction) {
        Matcher matcher = INSTALLMENT_PATTERN.matcher(transaction.getRawDescription());
        if (!matcher.find()) return null;
        int number = Integer.parseInt(matcher.group(1));
        int count = Integer.parseInt(matcher.group(2));
        if (number <= 0 || count <= 0 || number > count || transaction.getPurchaseDate() == null) return null;

        long allocations = allocationRepository.countByOrganizationIdAndFinancialTransactionId(
                organizationId, transaction.getId());
        long attachments = attachmentRepository.countByOrganizationIdAndFinancialTransactionId(
                organizationId, transaction.getId());
        long receipts = receiptRepository.countByOrganizationIdAndFinancialTransactionId(
                organizationId, transaction.getId());
        boolean classified = transaction.getCategory() != null || transaction.getClassifiedAt() != null;
        boolean modified = transaction.getUpdatedAt() != null;
        List<String> blockers = new ArrayList<>();
        if (transaction.getStatus() != FinancialTransactionStatus.SETTLED) blockers.add("STATUS_NOT_SETTLED");
        if (classified) blockers.add("CLASSIFIED");
        if (allocations > 0) blockers.add("ALLOCATIONS");
        if (attachments > 0) blockers.add("ATTACHMENTS");
        if (receipts > 0) blockers.add("RECEIPTS");
        if (modified) blockers.add("MODIFIED");

        return new BradescoInstallmentRepairPreviewItem(
                transaction.getId(), transaction.getCreditCardStatement().getId(),
                transaction.getRawDescription(), transaction.getPurchaseDate(),
                transaction.getPurchaseDate().plusMonths(number - 1L),
                number, count, transaction.getStatus(), classified,
                allocations, attachments, receipts, modified,
                blockers.isEmpty(), List.copyOf(blockers));
    }
}
