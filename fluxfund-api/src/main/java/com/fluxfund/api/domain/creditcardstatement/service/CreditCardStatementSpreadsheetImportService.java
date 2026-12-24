package com.fluxfund.api.domain.creditcardstatement.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.dto.CreditCardStatementImportResponse;
import com.fluxfund.api.domain.creditcardstatement.importer.BradescoCreditCardXlsxParser;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementRepository;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.TechnicalMovementType;
import com.fluxfund.api.domain.financialtransaction.dto.FinancialTransactionResponse;
import com.fluxfund.api.domain.financialtransaction.mapper.FinancialTransactionMapper;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.importbatch.ImportBatch;
import com.fluxfund.api.domain.importbatch.ImportBatchSourceType;
import com.fluxfund.api.domain.importbatch.ImportBatchStatus;
import com.fluxfund.api.domain.importbatch.repository.ImportBatchRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.exception.BusinessException;
import com.fluxfund.api.shared.exception.ResourceNotFoundException;
import com.fluxfund.api.shared.importer.ImportProfile;
import com.fluxfund.api.shared.importer.FileImportPreview;
import com.fluxfund.api.shared.importer.FileImportPreview.Status;
import com.fluxfund.api.shared.importer.ImportedTransactionRow;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class CreditCardStatementSpreadsheetImportService {

    private final CreditCardStatementRepository statementRepository;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final OrganizationAccessService organizationAccessService;
    private final BradescoCreditCardXlsxParser bradescoParser;
    private final ImportBatchRepository importBatchRepository;
    private final AuditLogService auditLogService;

    @Transactional(readOnly = true)
    public FileImportPreview preview(UUID organizationId, UUID statementId, ImportProfile profile, MultipartFile file) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        validateProfile(profile);
        validateStatement(statementRepository.findByIdAndOrganizationId(statementId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card statement not found")));
        return buildPreview(organizationId, statementId, profile, file, bradescoParser.parse(file));
    }

    private FileImportPreview buildPreview(UUID organizationId, UUID statementId, ImportProfile profile, MultipartFile file,
            List<ImportedTransactionRow> rows) {
        var items = FileImportPreview.rows(rows, row ->
                financialTransactionRepository.findByOrganizationIdAndCreditCardStatementIdAndExternalId(
                        organizationId, statementId, row.externalId())
                        .map(existing -> existing.getStatus() == FinancialTransactionStatus.CANCELED
                                ? Status.REVIEW : Status.DUPLICATE)
                        .orElse(Status.READY));
        return FileImportPreview.create(organizationId, statementId, profile.name(), file, items, null);
    }

    public CreditCardStatementImportResponse importFile(
            UUID organizationId,
            UUID statementId,
            ImportProfile profile,
            MultipartFile file) {
        return importFile(organizationId, statementId, profile, file, null);
    }

    public CreditCardStatementImportResponse importFile(UUID organizationId, UUID statementId, ImportProfile profile,
            MultipartFile file, FileImportPreview.Selection selection) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        validateProfile(profile);

        CreditCardStatement statement = statementRepository
                .findByIdAndOrganizationIdForUpdate(statementId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card statement not found"));

        validateStatement(statement);

        List<ImportedTransactionRow> rows = bradescoParser.parse(file);
        Set<Integer> selected = selection == null ? null
                : buildPreview(organizationId, statementId, profile, file, rows).validate(selection);

        Organization organization = statement.getOrganization();
        Account creditCardAccount = statement.getCreditCardAccount();
        ImportBatch importBatch = createImportBatch(organization, creditCardAccount, profile, file);

        int imported = 0;
        int ignoredDuplicates = 0;
        int failed = 0;
        List<String> errors = new ArrayList<>();
        List<FinancialTransactionResponse> importedItems = new ArrayList<>();

        for (int index = 0; index < rows.size(); index++) {
            if (selected != null && !selected.contains(index)) continue;
            ImportedTransactionRow row = rows.get(index);
            try {
                boolean alreadyExists = financialTransactionRepository
                        .existsByOrganizationIdAndCreditCardStatementIdAndExternalId(
                                organizationId,
                                statementId,
                                row.externalId());

                if (alreadyExists) {
                    ignoredDuplicates++;
                    continue;
                }

                FinancialTransaction transaction = createCreditCardItem(
                        organization,
                        creditCardAccount,
                        statement,
                        row);

                transaction.setImportBatch(importBatch);

                FinancialTransaction savedTransaction = financialTransactionRepository.save(transaction);

                importedItems.add(FinancialTransactionMapper.toResponse(savedTransaction));
                imported++;
            } catch (Exception exception) {
                failed++;
                errors.add("Erro ao importar linha: " + exception.getMessage());
            }
        }

        importBatch.setImportedCount(imported);
        importBatch.setIgnoredDuplicatesCount(ignoredDuplicates);
        importBatch.setFailedCount(failed);
        importBatchRepository.save(importBatch);

        auditLogService.record(
                organizationId,
                AuditEntityType.IMPORT_BATCH,
                importBatch.getId(),
                AuditAction.IMPORT_CREDIT_CARD_XLSX,
                "Credit card XLSX batch %s imported into statement %s: imported=%d, duplicates=%d, failed=%d"
                        .formatted(importBatch.getId(), statementId, imported, ignoredDuplicates, failed));

        return new CreditCardStatementImportResponse(
                imported,
                0,
                0,
                0,
                ignoredDuplicates,
                importedItems,
                0,
                failed,
                List.of(),
                errors);
    }

    private void validateProfile(ImportProfile profile) {
        if (profile != ImportProfile.BRADESCO_CREDIT_CARD_XLSX) {
            throw new BusinessException("Perfil de importação inválido para fatura de cartão.");
        }
    }

    private void validateStatement(CreditCardStatement statement) {
        if (statement.getStatus() == CreditCardStatementStatus.PAID
                || statement.getStatus() == CreditCardStatementStatus.CANCELED) {
            throw new BusinessException("Cannot import items into paid or canceled statements");
        }
    }

    private ImportBatch createImportBatch(
            Organization organization,
            Account account,
            ImportProfile profile,
            MultipartFile file) {
        ImportBatch batch = new ImportBatch();
        batch.setOrganization(organization);
        batch.setAccount(account);
        batch.setSourceType(ImportBatchSourceType.CREDIT_CARD_XLSX);
        batch.setImportProfile(profile.name());
        batch.setOriginalFilename(resolveOriginalFilename(file));
        batch.setStatus(ImportBatchStatus.ACTIVE);
        batch.setImportedCount(0);
        batch.setIgnoredDuplicatesCount(0);
        batch.setFailedCount(0);
        batch.setImportedAt(LocalDateTime.now());
        return importBatchRepository.save(batch);
    }

    private String resolveOriginalFilename(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank()) {
            return "fatura-bradesco.xlsx";
        }
        String sanitized = filename.replace("\\", "_").replace("/", "_")
                .replace("\r", "_").replace("\n", "_").trim();
        return sanitized.length() <= 255 ? sanitized : sanitized.substring(0, 250) + ".xlsx";
    }

    private FinancialTransaction createCreditCardItem(
            Organization organization,
            Account creditCardAccount,
            CreditCardStatement statement,
            ImportedTransactionRow row) {

        BigDecimal amount = row.amount();

        if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("Valor da transação deve ser diferente de zero.");
        }

        boolean statementCredit = amount.compareTo(BigDecimal.ZERO) < 0;

        FinancialTransaction transaction = new FinancialTransaction();

        transaction.setOrganization(organization);
        transaction.setAccount(creditCardAccount);
        transaction.setCreditCardStatement(statement);

        transaction.setCategory(null);
        transaction.setType(FinancialTransactionType.EXPENSE);
        transaction.setSource(FinancialTransactionSource.CREDIT_CARD);

        BigDecimal absoluteAmount = amount.abs();
        transaction.setStatus(FinancialTransactionStatus.SETTLED);

        LocalDate originalPurchaseDate = row.date();
        LocalDate effectiveDate = row.installmentNumber() == null
                ? originalPurchaseDate
                : originalPurchaseDate.plusMonths(row.installmentNumber() - 1L);

        transaction.setOriginalPurchaseDate(originalPurchaseDate);
        transaction.setPurchaseDate(effectiveDate);
        transaction.setDueDate(statement.getDueDate());
        transaction.setSettlementDate(effectiveDate);
        transaction.setInstallmentNumber(row.installmentNumber());
        transaction.setInstallmentCount(row.installmentCount());
        transaction.setExpectedAmount(absoluteAmount);
        transaction.setSettledAmount(absoluteAmount);

        transaction.setInterestAmount(BigDecimal.ZERO);
        transaction.setDiscountAmount(BigDecimal.ZERO);

        if (statementCredit) {
            transaction.markAsTechnicalMovement(TechnicalMovementType.CREDIT_CARD_STATEMENT_CREDIT);
        }

        transaction.setRawDescription(row.description());
        transaction.setDescription("");

        transaction.setImportedAt(LocalDateTime.now());
        transaction.setDocumentNumber(row.documentNumber());
        transaction.setExternalId(row.externalId());
        transaction.setClassifiedAt(null);

        return transaction;
    }
}
