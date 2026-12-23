package com.fluxfund.api.domain.financialtransaction.service;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.account.repository.AccountRepository;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.TechnicalMovementType;
import com.fluxfund.api.domain.financialtransaction.dto.ImportOfxResponse;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportConfirmRequest;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportPreviewExistingTransaction;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportPreviewItem;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportPreviewResponse;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportPreviewStatus;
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
import com.fluxfund.api.shared.ofx.OfxTextNormalizer;
import com.webcohesion.ofx4j.domain.data.MessageSetType;
import com.webcohesion.ofx4j.domain.data.ResponseEnvelope;
import com.webcohesion.ofx4j.domain.data.banking.BankStatementResponse;
import com.webcohesion.ofx4j.domain.data.banking.BankStatementResponseTransaction;
import com.webcohesion.ofx4j.domain.data.banking.BankingResponseMessageSet;
import com.webcohesion.ofx4j.domain.data.common.Transaction;
import com.webcohesion.ofx4j.io.AggregateUnmarshaller;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class OfxImportService {

        private final FinancialTransactionRepository financialTransactionRepository;
        private final OrganizationRepository organizationRepository;
        private final AccountRepository accountRepository;
        private final OrganizationAccessService organizationAccessService;
        private final AuditLogService auditLogService;
        private final OfxTextNormalizer ofxTextNormalizer;
        private final ImportBatchRepository importBatchRepository;
        private final NubankPixCreditBridgeDetector technicalMovementDetector;

        public OfxImportPreviewResponse preview(
                        UUID organizationId,
                        UUID accountId,
                        LocalDate periodStart,
                        LocalDate periodEnd,
                        MultipartFile file) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);
                validateFile(file);
                accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

                List<Transaction> transactions = readTransactions(file);
                List<LocalDate> dates = transactions.stream()
                                .filter(item -> item.getDatePosted() != null)
                                .map(this::settlementDate)
                                .toList();
                LocalDate fileStart = dates.stream().min(LocalDate::compareTo).orElse(null);
                LocalDate fileEnd = dates.stream().max(LocalDate::compareTo).orElse(null);
                LocalDate selectedStart = periodStart != null ? periodStart : fileStart;
                LocalDate selectedEnd = periodEnd != null ? periodEnd : fileEnd;
                validatePeriod(selectedStart, selectedEnd);

                List<OfxImportPreviewItem> items = new ArrayList<>();
                for (Transaction transaction : transactions) {
                        String externalId = normalizeExternalId(transaction);
                        if (externalId == null || externalId.isBlank() || transaction.getAmount() == null
                                        || transaction.getDatePosted() == null) {
                                continue;
                        }
                        items.add(buildPreviewItem(
                                        organizationId, accountId, transaction, externalId,
                                        selectedStart, selectedEnd, items));
                }

                return new OfxImportPreviewResponse(
                                selectedStart, selectedEnd, fileStart, fileEnd, List.copyOf(items));
        }

        public ImportOfxResponse confirmImport(
                        UUID organizationId,
                        UUID accountId,
                        OfxImportConfirmRequest request,
                        MultipartFile file) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);
                validateFile(file);
                validatePeriod(request.periodStart(), request.periodEnd());
                Organization organization = organizationRepository.findByIdAndActiveTrue(organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));
                Account account = accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

                List<Transaction> transactions = readTransactions(file);
                Map<String, TechnicalMovementType> technicalMovements = technicalMovementDetector.detect(transactions);
                Set<String> selected = safeSet(request.selectedExternalIds());
                Set<String> confirmedPossible = safeSet(request.confirmedPossibleDuplicateExternalIds());
                Set<String> confirmedCollisions = safeSet(request.confirmedExternalIdCollisionExternalIds());
                Set<String> confirmedOutside = safeSet(request.confirmedOutsidePeriodExternalIds());

                ImportBatch importBatch = createImportBatch(organization, account, file);
                int imported = 0;
                int ignoredDuplicates = 0;
                int failed = 0;
                List<String> errors = new ArrayList<>();
                List<OfxImportPreviewItem> seenItems = new ArrayList<>();

                for (Transaction transaction : transactions) {
                        String externalId = normalizeExternalId(transaction);
                        if (externalId == null || !selected.contains(externalId)) continue;
                        try {
                                OfxImportPreviewItem item = buildPreviewItem(
                                                organizationId, accountId, transaction, externalId,
                                                request.periodStart(), request.periodEnd(), seenItems);
                                if (item.status() == OfxImportPreviewStatus.EXACT_DUPLICATE) {
                                        ignoredDuplicates++;
                                        continue;
                                }
                                if (item.status() == OfxImportPreviewStatus.POSSIBLE_DUPLICATE
                                                && !confirmedPossible.contains(externalId)) {
                                        failed++;
                                        errors.add("Possível duplicata não confirmada: " + externalId);
                                        continue;
                                }
                                if (item.status() == OfxImportPreviewStatus.EXTERNAL_ID_COLLISION
                                                && !confirmedCollisions.contains(externalId)) {
                                        failed++;
                                        errors.add("Colisão de identificador bancário não confirmada: " + externalId);
                                        continue;
                                }
                                if (item.outsideSelectedPeriod() && !confirmedOutside.contains(externalId)) {
                                        failed++;
                                        errors.add("Transação fora do período não confirmada: " + externalId);
                                        continue;
                                }

                                FinancialTransaction financialTransaction = createFinancialTransactionFromOfx(
                                                organization, account, transaction, externalId);
                                TechnicalMovementType technicalMovementType = technicalMovements.get(externalId);
                                if (technicalMovementType != null) {
                                        financialTransaction.markAsTechnicalMovement(technicalMovementType);
                                }
                                financialTransaction.setImportBatch(importBatch);
                                financialTransactionRepository.save(financialTransaction);
                                imported++;
                                seenItems.add(item);
                        } catch (Exception exception) {
                                failed++;
                                errors.add("Erro ao importar transação: " + exception.getMessage());
                        }
                }

                importBatch.setImportedCount(imported);
                importBatch.setIgnoredDuplicatesCount(ignoredDuplicates);
                importBatch.setFailedCount(failed);
                importBatchRepository.save(importBatch);
                auditLogService.record(
                                organizationId, AuditEntityType.OFX_IMPORT, accountId, AuditAction.IMPORT_OFX,
                                "Confirmed OFX batch %s imported for period %s..%s: imported=%d, duplicates=%d, failed=%d"
                                                .formatted(importBatch.getId(), request.periodStart(), request.periodEnd(),
                                                                imported, ignoredDuplicates, failed));
                return new ImportOfxResponse(imported, ignoredDuplicates, failed, errors, importBatch.getId());
        }

        public ImportOfxResponse importOfx(
                        UUID organizationId,
                        UUID accountId,
                        MultipartFile file) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);
                validateFile(file);

                Organization organization = organizationRepository.findByIdAndActiveTrue(organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

                Account account = accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

                ImportBatch importBatch = new ImportBatch();
                importBatch.setOrganization(organization);
                importBatch.setAccount(account);
                importBatch.setSourceType(ImportBatchSourceType.OFX);
                importBatch.setImportProfile(null);
                importBatch.setOriginalFilename(resolveOriginalFilename(file));
                importBatch.setStatus(ImportBatchStatus.ACTIVE);
                importBatch.setImportedCount(0);
                importBatch.setIgnoredDuplicatesCount(0);
                importBatch.setFailedCount(0);
                importBatch.setImportedAt(LocalDateTime.now());
                importBatch = importBatchRepository.save(importBatch);

                int imported = 0;
                int ignoredDuplicates = 0;
                int failed = 0;
                List<String> errors = new ArrayList<>();
                List<OfxImportPreviewItem> seenItems = new ArrayList<>();

                try (InputStream inputStream = file.getInputStream()) {
                        AggregateUnmarshaller<ResponseEnvelope> unmarshaller = new AggregateUnmarshaller<>(
                                        ResponseEnvelope.class);
                        ResponseEnvelope envelope = unmarshaller.unmarshal(inputStream);

                        BankingResponseMessageSet bankResponse = (BankingResponseMessageSet) envelope
                                        .getMessageSet(MessageSetType.banking);

                        if (bankResponse == null || bankResponse.getStatementResponses() == null
                                        || bankResponse.getStatementResponses().isEmpty()) {
                                throw new BusinessException("OFX file não contém resposta de extrato bancário.");
                        }

                        BankStatementResponseTransaction statementTransaction = bankResponse.getStatementResponses()
                                        .get(0);
                        BankStatementResponse statement = statementTransaction.getMessage();

                        List<Transaction> transactions = statement.getTransactionList().getTransactions();

                        Map<String, TechnicalMovementType> technicalMovements = technicalMovementDetector
                                        .detect(transactions);

                        for (Transaction ofxTransaction : transactions) {
                                try {
                                        String externalId = normalizeExternalId(ofxTransaction);

                                        if (externalId == null || externalId.isBlank()) {
                                                failed++;
                                                errors.add("Transação sem FITID ignorada.");
                                                continue;
                                        }

                                        LocalDate transactionDate = settlementDate(ofxTransaction);
                                        OfxImportPreviewItem safetyCheck = buildPreviewItem(
                                                        organizationId,
                                                        accountId,
                                                        ofxTransaction,
                                                        externalId,
                                                        transactionDate,
                                                        transactionDate,
                                                        seenItems);

                                        if (safetyCheck.status() == OfxImportPreviewStatus.EXACT_DUPLICATE) {
                                                ignoredDuplicates++;
                                                continue;
                                        }

                                        if (safetyCheck.status() == OfxImportPreviewStatus.POSSIBLE_DUPLICATE
                                                        || safetyCheck.status() == OfxImportPreviewStatus.EXTERNAL_ID_COLLISION) {
                                                failed++;
                                                errors.add("Transação que exige confirmação não importada pelo fluxo legado: "
                                                                + externalId
                                                                + ". Use o preview para comparar e confirmar explicitamente.");
                                                continue;
                                        }

                                        FinancialTransaction financialTransaction = createFinancialTransactionFromOfx(
                                                        organization,
                                                        account,
                                                        ofxTransaction,
                                                        externalId);

                                        TechnicalMovementType technicalMovementType = technicalMovements.get(externalId);

                                        if (technicalMovementType != null) {
                                                financialTransaction.markAsTechnicalMovement(technicalMovementType);
                                        }

                                        financialTransaction.setImportBatch(importBatch);

                                        financialTransactionRepository.save(financialTransaction);
                                        imported++;
                                        seenItems.add(safetyCheck);

                                } catch (Exception exception) {
                                        failed++;
                                        errors.add("Erro ao importar transação: " + exception.getMessage());
                                }
                        }

                        importBatch.setImportedCount(imported);
                        importBatch.setIgnoredDuplicatesCount(ignoredDuplicates);
                        importBatch.setFailedCount(failed);
                        importBatchRepository.save(importBatch);

                        auditLogService.record(
                                        organizationId,
                                        AuditEntityType.OFX_IMPORT,
                                        accountId,
                                        AuditAction.IMPORT_OFX,
                                        "OFX batch %s imported for account %s: imported=%d, duplicates=%d, failed=%d"
                                                        .formatted(
                                                                        importBatch.getId(),
                                                                        accountId,
                                                                        imported,
                                                                        ignoredDuplicates,
                                                                        failed));

                        return new ImportOfxResponse(
                                        imported,
                                        ignoredDuplicates,
                                        failed,
                                        errors,
                                        importBatch.getId());
                } catch (Exception exception) {
                        throw new BusinessException("Could not import OFX file: " + exception.getMessage());
                }
        }

        private List<Transaction> readTransactions(MultipartFile file) {
                try (InputStream inputStream = file.getInputStream()) {
                        AggregateUnmarshaller<ResponseEnvelope> unmarshaller = new AggregateUnmarshaller<>(
                                        ResponseEnvelope.class);
                        ResponseEnvelope envelope = unmarshaller.unmarshal(inputStream);
                        BankingResponseMessageSet bankResponse = (BankingResponseMessageSet) envelope
                                        .getMessageSet(MessageSetType.banking);
                        if (bankResponse == null || bankResponse.getStatementResponses() == null
                                        || bankResponse.getStatementResponses().isEmpty()) {
                                throw new BusinessException("OFX file não contém resposta de extrato bancário.");
                        }
                        BankStatementResponse statement = bankResponse.getStatementResponses().get(0).getMessage();
                        return List.copyOf(statement.getTransactionList().getTransactions());
                } catch (BusinessException exception) {
                        throw exception;
                } catch (Exception exception) {
                        throw new BusinessException("Could not read OFX file: " + exception.getMessage());
                }
        }

        private OfxImportPreviewItem buildPreviewItem(
                        UUID organizationId,
                        UUID accountId,
                        Transaction transaction,
                        String externalId,
                        LocalDate periodStart,
                        LocalDate periodEnd,
                        List<OfxImportPreviewItem> seenItems) {
                LocalDate date = settlementDate(transaction);
                BigDecimal signedAmount = BigDecimal.valueOf(transaction.getAmount());
                FinancialTransactionType type = signedAmount.signum() > 0
                                ? FinancialTransactionType.INCOME
                                : FinancialTransactionType.EXPENSE;
                BigDecimal absoluteAmount = signedAmount.abs();
                String description = buildDescription(transaction);
                String documentNumber = transaction.getCheckNumber();
                boolean outsidePeriod = date.isBefore(periodStart) || date.isAfter(periodEnd);

                List<OfxImportPreviewExistingTransaction> sameExternalId = new ArrayList<>(
                                financialTransactionRepository
                                                .findAllByOrganizationIdAndAccountIdAndExternalId(
                                                                organizationId, accountId, externalId)
                                                .stream()
                                                .map(this::toExistingPreview)
                                                .toList());
                seenItems.stream()
                                .filter(item -> externalId.equals(item.externalId()))
                                .map(this::toExistingPreview)
                                .forEach(sameExternalId::add);

                OfxImportPreviewExistingTransaction exact = sameExternalId.stream()
                                .filter(existing -> hasSameEconomicIdentity(
                                                date, signedAmount, description, documentNumber, existing))
                                .findFirst()
                                .orElse(null);
                if (exact != null) {
                        return new OfxImportPreviewItem(
                                        externalId, date, signedAmount, description, documentNumber,
                                        OfxImportPreviewStatus.EXACT_DUPLICATE, outsidePeriod, false,
                                        "Mesmo FITID e mesma identidade econômica",
                                        exact);
                }

                if (!sameExternalId.isEmpty()) {
                        return new OfxImportPreviewItem(
                                        externalId, date, signedAmount, description, documentNumber,
                                        OfxImportPreviewStatus.EXTERNAL_ID_COLLISION, outsidePeriod, false,
                                        "Mesmo FITID, mas data, valor, descrição ou documento diferente",
                                        sameExternalId.get(0));
                }

                FinancialTransaction possible = financialTransactionRepository
                                .findFingerprintCandidates(
                                                organizationId, accountId, date, type, absoluteAmount)
                                .stream()
                                .filter(candidate -> hasSameEconomicIdentity(
                                                date, signedAmount, description, documentNumber,
                                                toExistingPreview(candidate)))
                                .findFirst().orElse(null);
                OfxImportPreviewExistingTransaction possiblePreview = possible == null
                                ? seenItems.stream()
                                                .filter(item -> !externalId.equals(item.externalId()))
                                                .map(this::toExistingPreview)
                                                .filter(existing -> hasSameEconomicIdentity(
                                                                date, signedAmount, description, documentNumber, existing))
                                                .findFirst().orElse(null)
                                : toExistingPreview(possible);
                if (possiblePreview != null) {
                        return new OfxImportPreviewItem(
                                        externalId, date, signedAmount, description, documentNumber,
                                        OfxImportPreviewStatus.POSSIBLE_DUPLICATE, outsidePeriod, false,
                                        "FITID diferente, mas mesma data, valor, descrição e documento",
                                        possiblePreview);
                }

                return new OfxImportPreviewItem(
                                externalId, date, signedAmount, description, documentNumber,
                                OfxImportPreviewStatus.NEW, outsidePeriod, !outsidePeriod,
                                outsidePeriod ? "Fora do período selecionado" : null, null);
        }

        private OfxImportPreviewExistingTransaction toExistingPreview(FinancialTransaction transaction) {
                BigDecimal amount = transaction.getExpectedAmount() == null
                                ? BigDecimal.ZERO
                                : transaction.getExpectedAmount().abs();
                if (transaction.getType() == FinancialTransactionType.EXPENSE) amount = amount.negate();
                return new OfxImportPreviewExistingTransaction(
                                transaction.getId(), transaction.getSettlementDate(), amount,
                                transaction.getRawDescription(), transaction.getDocumentNumber(),
                                transaction.getExternalId());
        }

        private OfxImportPreviewExistingTransaction toExistingPreview(OfxImportPreviewItem item) {
                return new OfxImportPreviewExistingTransaction(
                                null, item.date(), item.signedAmount(), item.description(),
                                item.documentNumber(), item.externalId());
        }

        private boolean hasSameEconomicIdentity(
                        LocalDate date,
                        BigDecimal signedAmount,
                        String description,
                        String documentNumber,
                        OfxImportPreviewExistingTransaction existing) {
                return date.equals(existing.date())
                                && signedAmount.compareTo(existing.signedAmount()) == 0
                                && normalizeFingerprint(description).equals(normalizeFingerprint(existing.description()))
                                && normalizeFingerprint(documentNumber)
                                                .equals(normalizeFingerprint(existing.documentNumber()));
        }

        private String normalizeFingerprint(String value) {
                if (value == null) return "";
                return Normalizer.normalize(value, Normalizer.Form.NFD)
                                .replaceAll("\\p{M}", "")
                                .replaceAll("[^\\p{Alnum}]", " ")
                                .replaceAll("\\s+", " ")
                                .trim()
                                .toUpperCase();
        }

        private LocalDate settlementDate(Transaction transaction) {
                return transaction.getDatePosted().toInstant()
                                .atZone(ZoneId.systemDefault()).toLocalDate();
        }

        private Set<String> safeSet(List<String> values) {
                return values == null ? Set.of() : Set.copyOf(values);
        }

        private void validatePeriod(LocalDate start, LocalDate end) {
                if (start == null || end == null || start.isAfter(end)) {
                        throw new BusinessException("Período de importação inválido.");
                }
        }

        private ImportBatch createImportBatch(
                        Organization organization,
                        Account account,
                        MultipartFile file) {
                ImportBatch batch = new ImportBatch();
                batch.setOrganization(organization);
                batch.setAccount(account);
                batch.setSourceType(ImportBatchSourceType.OFX);
                batch.setImportProfile(null);
                batch.setOriginalFilename(resolveOriginalFilename(file));
                batch.setStatus(ImportBatchStatus.ACTIVE);
                batch.setImportedCount(0);
                batch.setIgnoredDuplicatesCount(0);
                batch.setFailedCount(0);
                batch.setImportedAt(LocalDateTime.now());
                return importBatchRepository.save(batch);
        }

        private void validateFile(MultipartFile file) {
                if (file == null || file.isEmpty()) {
                        throw new BusinessException("OFX file is required");
                }

                String filename = file.getOriginalFilename();

                if (filename == null || !filename.toLowerCase().endsWith(".ofx")) {
                        throw new BusinessException("File must be an OFX file");
                }
        }

        private FinancialTransaction createFinancialTransactionFromOfx(
                        Organization organization,
                        Account account,
                        Transaction ofxTransaction,
                        String externalId) {
                Double amountDouble = ofxTransaction.getAmount();

                if (amountDouble == null) {
                        throw new BusinessException("Transaction amount must be provided");
                }

                BigDecimal amount = BigDecimal.valueOf(amountDouble);

                if (amount.compareTo(BigDecimal.ZERO) == 0) {
                        throw new BusinessException("Transaction amount must be different from zero");
                }

                FinancialTransactionType type = amount.compareTo(BigDecimal.ZERO) > 0
                                ? FinancialTransactionType.INCOME
                                : FinancialTransactionType.EXPENSE;

                BigDecimal absoluteAmount = amount.abs();

                LocalDate settlementDate = ofxTransaction.getDatePosted()
                                .toInstant()
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate();

                String rawDescription = buildDescription(ofxTransaction);

                FinancialTransaction financialTransaction = new FinancialTransaction();

                financialTransaction.setOrganization(organization);
                financialTransaction.setAccount(account);
                financialTransaction.setCategory(null);
                financialTransaction.setType(type);
                financialTransaction.setSource(FinancialTransactionSource.OFX);
                financialTransaction.setStatus(FinancialTransactionStatus.SETTLED);
                financialTransaction.setDueDate(settlementDate);
                financialTransaction.setSettlementDate(settlementDate);
                financialTransaction.setExpectedAmount(absoluteAmount);
                financialTransaction.setSettledAmount(absoluteAmount);
                financialTransaction.setInterestAmount(BigDecimal.ZERO);
                financialTransaction.setDiscountAmount(BigDecimal.ZERO);
                financialTransaction.setRawDescription(rawDescription);
                financialTransaction.setDescription("");
                financialTransaction.setImportedAt(LocalDateTime.now());
                financialTransaction.setDocumentNumber(ofxTransaction.getCheckNumber());
                financialTransaction.setExternalId(externalId);
                financialTransaction.setImportIdentityKey(buildImportIdentityKey(
                                externalId, settlementDate, amount, rawDescription,
                                ofxTransaction.getCheckNumber()));
                financialTransaction.setClassifiedAt(null);

                return financialTransaction;
        }

        private String normalizeExternalId(Transaction transaction) {
                if (transaction.getId() == null) {
                        return null;
                }

                return transaction.getId();
        }

        private String buildImportIdentityKey(
                        String externalId,
                        LocalDate date,
                        BigDecimal signedAmount,
                        String description,
                        String documentNumber) {
                String canonicalIdentity = String.join("\u001f",
                                externalId,
                                date.toString(),
                                signedAmount.stripTrailingZeros().toPlainString(),
                                normalizeFingerprint(description),
                                normalizeFingerprint(documentNumber));
                try {
                        return HexFormat.of().formatHex(
                                        MessageDigest.getInstance("SHA-256")
                                                        .digest(canonicalIdentity.getBytes(StandardCharsets.UTF_8)));
                } catch (NoSuchAlgorithmException exception) {
                        throw new IllegalStateException("SHA-256 is not available", exception);
                }
        }

        private String buildDescription(
                        Transaction transaction) {

                if (transaction.getMemo() != null
                                && !transaction.getMemo().isBlank()) {

                        return normalizeDescription(
                                        transaction.getMemo());
                }

                if (transaction.getName() != null
                                && !transaction.getName().isBlank()) {

                        return normalizeDescription(
                                        transaction.getName());
                }

                return "Transação importada via OFX";
        }

        private String normalizeDescription(
                        String value) {

                return ofxTextNormalizer
                                .normalize(value)
                                .trim();
        }

        private String resolveOriginalFilename(
                        MultipartFile file) {

                String filename = file.getOriginalFilename();

                if (filename == null
                                || filename.isBlank()) {

                        return "importacao.ofx";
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
                                + ".ofx";
        }
}
