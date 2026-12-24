package com.fluxfund.api.domain.financialtransaction.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.account.AccountType;
import com.fluxfund.api.domain.account.repository.AccountRepository;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.dto.ImportOfxResponse;
import com.fluxfund.api.domain.financialtransaction.importer.MercadoPagoAccountCsvParser;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.importbatch.ImportBatch;
import com.fluxfund.api.domain.importbatch.ImportBatchSourceType;
import com.fluxfund.api.domain.importbatch.ImportBatchStatus;
import com.fluxfund.api.domain.importbatch.repository.ImportBatchRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.domain.organization.repository.OrganizationRepository;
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
public class FinancialTransactionCsvImportService {

    private final FinancialTransactionRepository financialTransactionRepository;
    private final OrganizationRepository organizationRepository;
    private final AccountRepository accountRepository;
    private final OrganizationAccessService organizationAccessService;
    private final MercadoPagoAccountCsvParser mercadoPagoParser;
    private final ImportBatchRepository importBatchRepository;

    @Transactional(readOnly = true)
    public FileImportPreview preview(UUID organizationId, UUID accountId, ImportProfile profile, MultipartFile file) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        validateProfile(profile);
        validateAccount(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found")));
        return buildPreview(organizationId, accountId, profile, file, mercadoPagoParser.parse(file));
    }

    private FileImportPreview buildPreview(UUID organizationId, UUID accountId, ImportProfile profile, MultipartFile file,
            List<ImportedTransactionRow> rows) {
        var items = FileImportPreview.rows(rows, row ->
                financialTransactionRepository.existsByOrganizationIdAndAccountIdAndExternalId(
                        organizationId, accountId, row.externalId()) ? Status.DUPLICATE : Status.READY);
        return FileImportPreview.create(organizationId, accountId, profile.name(), file, items, null);
    }

    public ImportOfxResponse importCsv(
            UUID organizationId,
            UUID accountId,
            ImportProfile profile,
            MultipartFile file) {
        return importCsv(organizationId, accountId, profile, file, null);
    }

    public ImportOfxResponse importCsv(UUID organizationId, UUID accountId, ImportProfile profile,
            MultipartFile file, FileImportPreview.Selection selection) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        validateProfile(profile);

        Organization organization = organizationRepository.findByIdAndActiveTrue(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

        Account account = accountRepository.findActiveForImport(accountId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

        validateAccount(account);
        List<ImportedTransactionRow> rows = mercadoPagoParser.parse(file);
        Set<Integer> selected = selection == null ? null
                : buildPreview(organizationId, accountId, profile, file, rows).validate(selection);

        ImportBatch importBatch = new ImportBatch();

        importBatch.setOrganization(
                organization);

        importBatch.setAccount(
                account);

        importBatch.setSourceType(
                ImportBatchSourceType.CSV);

        importBatch.setImportProfile(
                profile.name());

        importBatch.setOriginalFilename(
                resolveOriginalFilename(
                        file));

        importBatch.setStatus(
                ImportBatchStatus.ACTIVE);

        importBatch.setImportedCount(
                0);

        importBatch.setIgnoredDuplicatesCount(
                0);

        importBatch.setFailedCount(
                0);

        importBatch.setImportedAt(
                LocalDateTime.now());

        importBatch = importBatchRepository.save(
                importBatch);

        int imported = 0;
        int ignoredDuplicates = 0;
        int failed = 0;
        List<String> errors = new ArrayList<>();

        for (int index = 0; index < rows.size(); index++) {
            if (selected != null && !selected.contains(index)) continue;
            ImportedTransactionRow row = rows.get(index);
            try {
                boolean alreadyExists = financialTransactionRepository
                        .existsByOrganizationIdAndAccountIdAndExternalId(
                                organizationId,
                                accountId,
                                row.externalId());

                if (alreadyExists) {
                    ignoredDuplicates++;
                    continue;
                }

                FinancialTransaction transaction = createBankTransaction(
                        organization,
                        account,
                        row);

                transaction.setImportBatch(importBatch);

                financialTransactionRepository.save(transaction);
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

        return new ImportOfxResponse(
                imported,
                ignoredDuplicates,
                failed,
                errors,
                importBatch.getId());
    }

    private void validateProfile(ImportProfile profile) {
        if (profile != ImportProfile.MERCADO_PAGO_ACCOUNT_CSV) {
            throw new BusinessException("Perfil de importação inválido para extrato bancário CSV.");
        }
    }

    private void validateAccount(Account account) {
        if (account.getType() == AccountType.CREDIT_CARD) {
            throw new BusinessException("CSV bancário não pode ser importado em conta de cartão.");
        }
    }

    private FinancialTransaction createBankTransaction(
            Organization organization,
            Account account,
            ImportedTransactionRow row) {

        BigDecimal amount = row.amount();

        if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) {
            throw new BusinessException("Valor da transação deve ser diferente de zero.");
        }

        FinancialTransactionType type = amount.compareTo(BigDecimal.ZERO) > 0
                ? FinancialTransactionType.INCOME
                : FinancialTransactionType.EXPENSE;

        BigDecimal absoluteAmount = amount.abs();

        FinancialTransaction transaction = new FinancialTransaction();

        transaction.setOrganization(organization);
        transaction.setAccount(account);
        transaction.setCategory(null);
        transaction.setType(type);
        transaction.setSource(FinancialTransactionSource.CSV);
        transaction.setStatus(FinancialTransactionStatus.SETTLED);

        transaction.setDueDate(row.date());
        transaction.setSettlementDate(row.date());

        transaction.setExpectedAmount(absoluteAmount);
        transaction.setSettledAmount(absoluteAmount);

        transaction.setInterestAmount(BigDecimal.ZERO);
        transaction.setDiscountAmount(BigDecimal.ZERO);

        transaction.setRawDescription(row.description());
        transaction.setDescription("");

        transaction.setImportedAt(LocalDateTime.now());
        transaction.setDocumentNumber(row.documentNumber());
        transaction.setExternalId(row.externalId());
        transaction.setClassifiedAt(null);

        return transaction;
    }

    private String resolveOriginalFilename(
            MultipartFile file) {

        String filename = file.getOriginalFilename();

        if (filename == null
                || filename.isBlank()) {

            return "importacao.csv";
        }

        String sanitized = filename
                .replace("\\", "_")
                .replace("/", "_")
                .replace("\r", "_")
                .replace("\n", "_")
                .trim();

        if (sanitized.length() <= 255) {
            return sanitized;
        }

        return sanitized
                .substring(
                        0,
                        251)
                + ".csv";
    }
}
