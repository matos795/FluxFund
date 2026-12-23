package com.fluxfund.api.domain.financialtransaction.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.account.AccountType;
import com.fluxfund.api.domain.account.mapper.AccountMapper;
import com.fluxfund.api.domain.account.repository.AccountRepository;
import com.fluxfund.api.domain.attachment.dto.AttachmentCountByTransactionProjection;
import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.beneficiary.Beneficiary;
import com.fluxfund.api.domain.beneficiary.FinancialPartyRole;
import com.fluxfund.api.domain.beneficiary.mapper.BeneficiaryMapper;
import com.fluxfund.api.domain.beneficiary.repository.BeneficiaryRepository;
import com.fluxfund.api.domain.category.Category;
import com.fluxfund.api.domain.category.mapper.CategoryMapper;
import com.fluxfund.api.domain.category.repository.CategoryRepository;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.service.CreditCardStatementCreditService;
import com.fluxfund.api.domain.financialcommitment.FinancialCommitment;
import com.fluxfund.api.domain.financialcommitment.FinancialCommitmentDirection;
import com.fluxfund.api.domain.financialcommitment.FinancialCommitmentRecurrence;
import com.fluxfund.api.domain.financialcommitment.repository.FinancialCommitmentRepository;
import com.fluxfund.api.domain.financialtransaction.ClassificationSuggestionConfidence;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.FiscalDocumentPolicy;
import com.fluxfund.api.domain.financialtransaction.TransferDirection;
import com.fluxfund.api.domain.financialtransaction.dto.BulkCancelFinancialTransactionsRequest;
import com.fluxfund.api.domain.financialtransaction.dto.BulkCancelFinancialTransactionsResponse;
import com.fluxfund.api.domain.financialtransaction.dto.ClassificationSuggestionAllocationResponse;
import com.fluxfund.api.domain.financialtransaction.dto.ClassificationSuggestionEvidenceResponse;
import com.fluxfund.api.domain.financialtransaction.dto.ClassifyFinancialTransactionRequest;
import com.fluxfund.api.domain.financialtransaction.dto.CreateAccountTransferRequest;
import com.fluxfund.api.domain.financialtransaction.dto.CreateFinancialTransactionRequest;
import com.fluxfund.api.domain.financialtransaction.dto.FinancialTransactionClassificationSuggestionResponse;
import com.fluxfund.api.domain.financialtransaction.dto.FinancialTransactionResponse;
import com.fluxfund.api.domain.financialtransaction.dto.TransferMatchCandidateResponse;
import com.fluxfund.api.domain.financialtransaction.dto.TransferMatchSuggestionResponse;
import com.fluxfund.api.domain.financialtransaction.dto.UpdateFinancialTransactionRequest;
import com.fluxfund.api.domain.financialtransaction.mapper.FinancialTransactionMapper;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.financialtransaction.specification.FinancialTransactionSpecification;
import com.fluxfund.api.domain.fund.Fund;
import com.fluxfund.api.domain.fund.mapper.FundMapper;
import com.fluxfund.api.domain.fund.repository.FundRepository;
import com.fluxfund.api.domain.fundtransfer.repository.FundTransferRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.domain.organization.repository.OrganizationRepository;
import com.fluxfund.api.domain.organizationsettings.OrganizationSettings;
import com.fluxfund.api.domain.organizationsettings.repository.OrganizationSettingsRepository;
import com.fluxfund.api.domain.transactionallocation.TransactionAllocation;
import com.fluxfund.api.domain.transactionallocation.dto.CreateTransactionAllocationRequest;
import com.fluxfund.api.domain.transactionallocation.dto.TransactionAllocationResponse;
import com.fluxfund.api.domain.transactionallocation.dto.UpdateTransactionAllocationRequest;
import com.fluxfund.api.domain.transactionallocation.mapper.TransactionAllocationMapper;
import com.fluxfund.api.domain.transactionallocation.repository.TransactionAllocationRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.exception.BusinessException;
import com.fluxfund.api.shared.exception.ResourceNotFoundException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class FinancialTransactionService {

        private final FinancialTransactionRepository repository;
        private final TransactionAllocationRepository allocationRepository;
        private final OrganizationRepository organizationRepository;
        private final AccountRepository accountRepository;
        private final CategoryRepository categoryRepository;
        private final FundRepository fundRepository;
        private final BeneficiaryRepository beneficiaryRepository;
        private final OrganizationSettingsRepository organizationSettingsRepository;
        private final AttachmentRepository attachmentRepository;
        private final OrganizationAccessService organizationAccessService;
        private final AuditLogService auditLogService;
        private final FundTransferRepository fundTransferRepository;
        private final FinancialTransactionDocumentPolicyService documentPolicyService;
        private final FinancialCommitmentRepository financialCommitmentRepository;
        private final CreditCardStatementCreditService creditCardStatementCreditService;
        private final FinancialTransactionClassificationSnapshotService classificationSnapshotService;

        private static final int CLASSIFICATION_HISTORY_LIMIT = 10;
        private static final int CLASSIFICATION_HISTORY_PAGE_SIZE = 250;
        private static final int CLASSIFICATION_HISTORY_LOOKBACK_MONTHS = 12;

        public FinancialTransactionResponse create(UUID organizationId, CreateFinancialTransactionRequest request) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                if (request.type() == FinancialTransactionType.TRANSFER) {
                        throw new BusinessException("Use the account transfer endpoint to create transfers");
                }

                Organization organization = organizationRepository.findById(organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Organization not found"));

                Account account = accountRepository
                                .findByIdAndOrganizationIdAndActiveTrue(request.accountId(), organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));

                Category category = null;

                if (request.categoryId() != null) {
                        category = categoryRepository
                                        .findByIdAndOrganizationIdAndActiveTrue(request.categoryId(), organizationId)
                                        .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
                }

                validateCategoryMatchesTransactionType(request.type(), category);

                FinancialTransaction financialTransaction = FinancialTransactionMapper.createEntity(request,
                                organization,
                                account, category);

                normalizeTransactionStatusAndAmounts(financialTransaction);

                documentPolicyService.normalizeAndValidate(financialTransaction);

                addInitialAllocations(organizationId, financialTransaction, request.allocations());

                addDefaultFundAllocationIfNeeded(organizationId, financialTransaction);

                validateTotalAllocatedAmount(financialTransaction);

                validateFundNegativePolicy(
                                organizationId,
                                financialTransaction.getId(),
                                Map.of(),
                                toImpactByFund(financialTransaction.getAllocations()));

                repository.save(financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                financialTransaction.getId(),
                                AuditAction.CREATE,
                                "Manual financial transaction created");

                return FinancialTransactionMapper.toResponse(financialTransaction);
        }

        @Transactional(readOnly = true)
        public Page<FinancialTransactionResponse> findAll(
                        UUID organizationId,
                        FinancialTransactionType type,
                        FinancialTransactionStatus status,
                        FinancialTransactionSource source,
                        UUID accountId,
                        UUID categoryId,
                        String description,
                        LocalDate settlementDateFrom,
                        LocalDate settlementDateTo,
                        Boolean onlyUnclassified,
                        Boolean onlyUnallocated,
                        UUID fundId,
                        Pageable pageable) {
                organizationAccessService.requireReadAccess(organizationId);

                Page<FinancialTransaction> transactions = repository
                                .findAll(FinancialTransactionSpecification.withFilters(
                                                organizationId,
                                                type,
                                                status,
                                                source,
                                                accountId,
                                                categoryId,
                                                description,
                                                settlementDateFrom,
                                                settlementDateTo,
                                                onlyUnclassified,
                                                onlyUnallocated,
                                                fundId),
                                                pageable);

                List<UUID> transactionIds = transactions.getContent()
                                .stream()
                                .map(FinancialTransaction::getId)
                                .toList();

                Map<UUID, AttachmentCountByTransactionProjection> attachmentCounts = transactionIds.isEmpty()
                                ? Map.of()
                                : attachmentRepository.countByTransactionIds(organizationId, transactionIds)
                                                .stream()
                                                .collect(Collectors.toMap(
                                                                AttachmentCountByTransactionProjection::financialTransactionId,
                                                                Function.identity()));

                return transactions.map(transaction -> {
                        AttachmentCountByTransactionProjection count = attachmentCounts.get(transaction.getId());

                        return FinancialTransactionMapper.toResponse(
                                        transaction,
                                        count != null ? count.totalCount() : 0,
                                        count != null ? count.paymentProofCount() : 0,
                                        count != null ? count.fiscalCount() : 0);
                });
        }

        @Transactional(readOnly = true)
        public FinancialTransactionResponse findById(UUID organizationId, UUID id) {
                organizationAccessService.requireReadAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                return FinancialTransactionMapper.toResponse(financialTransaction);
        }

        public FinancialTransactionResponse update(
                        UUID organizationId,
                        UUID id,
                        UpdateFinancialTransactionRequest request) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateUserManagedTransaction(financialTransaction);

                FinancialTransactionType type = Objects.requireNonNullElse(request.type(),
                                financialTransaction.getType());
                Category category = financialTransaction.getCategory();

                if (request.categoryId() != null) {
                        category = categoryRepository
                                        .findByIdAndOrganizationIdAndActiveTrue(request.categoryId(), organizationId)
                                        .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
                }

                validateTypeChangeAllowed(financialTransaction, type);

                validateCategoryMatchesTransactionType(type, category);

                validateSettlementRemovalAllowed(financialTransaction, request);

                validateCreditCardStatementAllowsChanges(financialTransaction);

                FinancialTransactionMapper.updateEntity(financialTransaction, request, type, category);

                normalizeTransactionStatusAndAmounts(financialTransaction);

                documentPolicyService.normalizeAndValidate(financialTransaction);

                validateTotalAllocatedAmount(financialTransaction);

                repository.save(financialTransaction);

                recalculateCreditCardStatementIfNeeded(organizationId, financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                financialTransaction.getId(),
                                AuditAction.UPDATE,
                                "Financial transaction updated");

                return FinancialTransactionMapper.toResponse(financialTransaction);
        }

        public void delete(UUID organizationId, UUID id) {

                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateCancellationAllowed(financialTransaction);

                applyCancellation(organizationId, financialTransaction);
        }

        public BulkCancelFinancialTransactionsResponse bulkCancel(UUID organizationId,
                        BulkCancelFinancialTransactionsRequest request) {

                organizationAccessService.requireFinanceWriteAccess(organizationId);

                List<FinancialTransaction> transactions = request.transactionIds()
                                .stream()
                                .distinct()
                                .map(id -> findFinancialTransactionById(organizationId, id))
                                .toList();

                for (FinancialTransaction transaction : transactions) {
                        validateCancellationAllowed(transaction);
                }

                for (FinancialTransaction transaction : transactions) {
                        applyCancellation(organizationId, transaction);
                }

                return new BulkCancelFinancialTransactionsResponse(transactions.size());
        }

        private void validateCancellationAllowed(FinancialTransaction financialTransaction) {

                validateUserManagedTransaction(financialTransaction);

                validateCreditCardStatementAllowsChanges(financialTransaction);

                if (financialTransaction.getStatus() == FinancialTransactionStatus.CANCELED) {
                        throw new BusinessException("Transaction already canceled");
                }

                if (financialTransaction.getType() == FinancialTransactionType.TRANSFER) {
                        throw new BusinessException(
                                        "Use the account transfer cancellation endpoint to cancel transfers");
                }
        }

        private void applyCancellation(UUID organizationId, FinancialTransaction financialTransaction) {

                financialTransaction.setStatus(FinancialTransactionStatus.CANCELED);

                repository.save(financialTransaction);

                recalculateCreditCardStatementIfNeeded(organizationId, financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                financialTransaction.getId(),
                                AuditAction.CANCEL,
                                "Financial transaction canceled");
        }

        private FinancialTransaction findFinancialTransactionById(
                        UUID organizationId,
                        UUID id) {
                return repository.findByIdAndOrganizationId(id, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("FinancialTransaction not found"));
        }

        public FinancialTransactionResponse classify(
                        UUID organizationId,
                        UUID id,
                        ClassifyFinancialTransactionRequest request) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateUserManagedTransaction(financialTransaction);

                if (financialTransaction.getStatus() == FinancialTransactionStatus.CANCELED) {
                        throw new BusinessException("Canceled transactions cannot be classified");
                }

                if (request.type() == FinancialTransactionType.TRANSFER) {
                        return classifyAsTransfer(organizationId, financialTransaction, request);
                }

                Category category = null;

                if (request.type() != FinancialTransactionType.TRANSFER) {
                        if (request.categoryId() == null) {
                                throw new BusinessException("Category is required for income and expense transactions");
                        }

                        category = categoryRepository
                                        .findByIdAndOrganizationIdAndActiveTrue(request.categoryId(), organizationId)
                                        .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
                }

                if (request.type() == FinancialTransactionType.TRANSFER && request.categoryId() != null) {
                        throw new BusinessException("Transfer transactions cannot have a category");
                }

                validateCategoryMatchesTransactionType(request.type(), category);

                validateCreditCardStatementAllowsChanges(financialTransaction);

                classificationSnapshotService.captureIfEligible(financialTransaction);

                financialTransaction.setType(request.type());
                financialTransaction.setCategory(category);
                financialTransaction.setDueDate(request.dueDate());
                financialTransaction.setSettlementDate(request.settlementDate());
                financialTransaction.setTransferDirection(null);
                financialTransaction.setTransferGroupId(null);
                financialTransaction.setTransferCounterpartyAccount(null);

                BigDecimal expectedAmount = Objects.requireNonNullElse(
                                request.expectedAmount(),
                                financialTransaction.getExpectedAmount());

                financialTransaction.setExpectedAmount(expectedAmount);

                financialTransaction.setSettledAmount(
                                Objects.requireNonNullElse(request.settledAmount(), expectedAmount));

                if (request.description() != null) {
                        financialTransaction.setDescription(request.description());
                }

                financialTransaction.setDocumentNumber(request.documentNumber());

                if (request.fiscalDocumentPolicy() != null) {
                        financialTransaction.setFiscalDocumentPolicy(request.fiscalDocumentPolicy());
                }

                financialTransaction.setFiscalDocumentNote(request.fiscalDocumentNote());

                normalizeTransactionStatusAndAmounts(financialTransaction);

                documentPolicyService.normalizeAndValidate(financialTransaction);

                Map<UUID, BigDecimal> oldImpactByFund = toImpactByFund(
                                financialTransaction.getAllocations());

                financialTransaction.getAllocations().clear();

                addInitialAllocations(organizationId, financialTransaction, request.allocations());

                addDefaultFundAllocationIfNeeded(organizationId, financialTransaction);

                validateTotalAllocatedAmount(financialTransaction);

                validateFundNegativePolicy(
                                organizationId,
                                financialTransaction.getId(),
                                oldImpactByFund,
                                toImpactByFund(financialTransaction.getAllocations()));

                repository.save(financialTransaction);

                recalculateCreditCardStatementIfNeeded(organizationId, financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                financialTransaction.getId(),
                                AuditAction.CLASSIFY,
                                "Financial transaction classified with category "
                                                + (category != null ? category.getId() : "<none>"));

                return FinancialTransactionMapper.toResponse(financialTransaction);
        }

        public TransactionAllocationResponse addAllocation(UUID organizationId, UUID id,
                        CreateTransactionAllocationRequest request) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateUserManagedTransaction(financialTransaction);

                TransactionAllocation allocation = buildAllocation(
                                organizationId,
                                financialTransaction,
                                request);

                validateAllocationRules(allocation);

                validateFundNegativePolicy(
                                organizationId,
                                financialTransaction.getId(),
                                Map.of(),
                                singleImpact(allocation));

                financialTransaction.addAllocation(allocation);

                TransactionAllocation savedAllocation = allocationRepository.saveAndFlush(allocation);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.TRANSACTION_ALLOCATION,
                                savedAllocation.getId(),
                                AuditAction.ADD_ALLOCATION,
                                "Allocation added to transaction " + financialTransaction.getId());

                return TransactionAllocationMapper.toResponse(savedAllocation);
        }

        public List<TransactionAllocationResponse> addAllocationsBatch(
                        UUID organizationId,
                        UUID id,
                        List<CreateTransactionAllocationRequest> requests) {

                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateUserManagedTransaction(financialTransaction);

                List<TransactionAllocation> allocations = requests.stream()
                                .map(request -> buildAllocation(
                                                organizationId,
                                                financialTransaction,
                                                request))
                                .toList();

                for (TransactionAllocation allocation : allocations) {
                        validateBasicAllocationRules(allocation);
                        financialTransaction.addAllocation(allocation);
                }

                validateTotalAllocatedAmount(financialTransaction);

                validateFundNegativePolicy(
                                organizationId,
                                financialTransaction.getId(),
                                Map.of(),
                                toImpactByFund(allocations));

                List<TransactionAllocation> savedAllocations = allocationRepository.saveAllAndFlush(allocations);

                for (TransactionAllocation allocation : savedAllocations) {
                        auditLogService.record(
                                        organizationId,
                                        AuditEntityType.TRANSACTION_ALLOCATION,
                                        allocation.getId(),
                                        AuditAction.ADD_ALLOCATION,
                                        "Allocation added through batch to transaction "
                                                        + financialTransaction.getId());
                }

                return savedAllocations.stream()
                                .map(TransactionAllocationMapper::toResponse)
                                .toList();
        }

        public TransactionAllocationResponse updateAllocation(UUID organizationId, UUID id, UUID allocationId,
                        UpdateTransactionAllocationRequest request) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateUserManagedTransaction(financialTransaction);

                TransactionAllocation allocation = financialTransaction.getAllocations().stream()
                                .filter(a -> a.getId().equals(allocationId))
                                .findFirst()
                                .orElseThrow(() -> new ResourceNotFoundException("TransactionAllocation not found"));

                Map<UUID, BigDecimal> oldImpactByFund = singleImpact(allocation);

                Fund fund = null;
                if (request.fundId() != null) {
                        fund = fundRepository.findByIdAndOrganizationIdAndActiveTrue(request.fundId(), organizationId)
                                        .orElseThrow(() -> new ResourceNotFoundException("Fund not found"));
                }

                FinancialCommitment previousCommitment = allocation.getFinancialCommitment();

                Beneficiary sourceParty = resolveFinancialParty(
                                organizationId,
                                request.sourcePartyId(),
                                FinancialPartyRole.INCOME_SOURCE,
                                "Income source");

                UUID recipientPartyId = resolveRecipientPartyId(
                                request.beneficiaryId(),
                                request.recipientPartyId());

                Beneficiary recipientParty = resolveFinancialParty(
                                organizationId,
                                recipientPartyId,
                                FinancialPartyRole.PAYMENT_RECIPIENT,
                                "Payment recipient");

                FinancialCommitment nextCommitment = resolveUpdatedFinancialCommitment(
                                organizationId,
                                previousCommitment,
                                request);

                TransactionAllocationMapper.updateEntity(
                                allocation,
                                request,
                                fund,
                                sourceParty,
                                recipientParty,
                                nextCommitment);

                boolean preservingSameCommitment = previousCommitment != null
                                && nextCommitment != null
                                && previousCommitment.getId().equals(nextCommitment.getId());

                validateBasicAllocationRules(allocation, preservingSameCommitment);
                validateTotalAllocatedAmount(financialTransaction);

                validateFundNegativePolicy(
                                organizationId,
                                financialTransaction.getId(),
                                oldImpactByFund,
                                singleImpact(allocation));

                repository.save(financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.TRANSACTION_ALLOCATION,
                                allocation.getId(),
                                AuditAction.UPDATE_ALLOCATION,
                                "Allocation updated for transaction " + financialTransaction.getId());

                return TransactionAllocationMapper.toResponse(allocation);
        }

        public TransactionAllocationResponse linkFinancialCommitment(
                        UUID organizationId,
                        UUID transactionId,
                        UUID allocationId,
                        UUID financialCommitmentId) {

                organizationAccessService
                                .requireFinanceWriteAccess(
                                                organizationId);

                FinancialTransaction transaction = findFinancialTransactionById(
                                organizationId,
                                transactionId);

                validateUserManagedTransaction(transaction);

                TransactionAllocation allocation = transaction
                                .getAllocations()
                                .stream()

                                .filter(
                                                item -> item.getId()
                                                                .equals(
                                                                                allocationId))

                                .findFirst()

                                .orElseThrow(
                                                () -> new ResourceNotFoundException(
                                                                "Transaction allocation not found"));

                if (allocation.getFinancialCommitment() != null) {

                        if (allocation
                                        .getFinancialCommitment()
                                        .getId()
                                        .equals(
                                                        financialCommitmentId)) {

                                return TransactionAllocationMapper
                                                .toResponse(
                                                                allocation);
                        }

                        throw new BusinessException(
                                        "Allocation is already linked to another financial commitment");
                }

                FinancialCommitment commitment = resolveFinancialCommitment(

                                organizationId,

                                financialCommitmentId);

                allocation.setFinancialCommitment(
                                commitment);

                validateBasicAllocationRules(
                                allocation);

                TransactionAllocation saved = allocationRepository
                                .saveAndFlush(
                                                allocation);

                auditLogService.record(

                                organizationId,

                                AuditEntityType.TRANSACTION_ALLOCATION,

                                saved.getId(),

                                AuditAction.UPDATE_ALLOCATION,

                                "Historical allocation linked to financial commitment "
                                                + financialCommitmentId);

                return TransactionAllocationMapper.toResponse(saved);
        }

        public void removeAllocation(UUID organizationId, UUID id, UUID allocationId) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction financialTransaction = findFinancialTransactionById(organizationId, id);

                validateUserManagedTransaction(financialTransaction);

                TransactionAllocation allocation = financialTransaction.getAllocations().stream()
                                .filter(a -> a.getId().equals(allocationId))
                                .findFirst()
                                .orElseThrow(() -> new ResourceNotFoundException("TransactionAllocation not found"));

                financialTransaction.removeAllocation(allocation);

                repository.save(financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.TRANSACTION_ALLOCATION,
                                allocationId,
                                AuditAction.REMOVE_ALLOCATION,
                                "Allocation removed from transaction " + financialTransaction.getId());
        }

        @Transactional(readOnly = true)
        public List<TransactionAllocationResponse> findAllByTransaction(
                        UUID organizationId,
                        UUID transactionId) {
                organizationAccessService.requireReadAccess(organizationId);

                FinancialTransaction transaction = repository
                                .findByIdAndOrganizationId(transactionId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Financial transaction not found"));

                return transaction.getAllocations()
                                .stream()
                                .map(TransactionAllocationMapper::toResponse)
                                .toList();
        }

        @Transactional
        public List<FinancialTransactionResponse> createAccountTransfer(
                        UUID organizationId,
                        CreateAccountTransferRequest request) {

                organizationAccessService.requireFinanceWriteAccess(organizationId);

                if (request.sourceAccountId().equals(request.destinationAccountId())) {
                        throw new BusinessException("Source and destination accounts must be different");
                }

                Account sourceAccount = accountRepository
                                .findByIdAndOrganizationIdAndActiveTrue(request.sourceAccountId(), organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Source account not found"));

                Account destinationAccount = accountRepository
                                .findByIdAndOrganizationIdAndActiveTrue(request.destinationAccountId(), organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Destination account not found"));

                if (sourceAccount.getType() == AccountType.CREDIT_CARD
                                || destinationAccount.getType() == AccountType.CREDIT_CARD) {
                        throw new BusinessException("Credit card accounts cannot be used in account transfers");
                }

                if (request.matchingTransactionId() != null) {
                        return createAndPairManualTransfer(
                                        organizationId,
                                        request,
                                        sourceAccount,
                                        destinationAccount);
                }

                if (!request.allowUnmatchedCreation()
                                && hasCompatibleTransferMovement(
                                                organizationId,
                                                sourceAccount,
                                                destinationAccount,
                                                request.transferDate(),
                                                request.amount())) {
                        throw new BusinessException(
                                        "Existe uma movimentação compatível em outra conta. "
                                                        + "Vincule a movimentação ou confirme explicitamente "
                                                        + "a criação sem correspondência.");
                }

                UUID transferGroupId = UUID.randomUUID();

                String description = request.description() != null && !request.description().isBlank()
                                ? request.description().trim()
                                : "Transferência entre contas";

                FinancialTransaction outTransaction = new FinancialTransaction();

                outTransaction.setOrganization(sourceAccount.getOrganization());
                outTransaction.setAccount(sourceAccount);
                outTransaction.setType(FinancialTransactionType.TRANSFER);
                outTransaction.setSource(FinancialTransactionSource.MANUAL);
                outTransaction.setStatus(FinancialTransactionStatus.SETTLED);
                outTransaction.setTransferDirection(TransferDirection.OUT);
                outTransaction.setTransferGroupId(transferGroupId);
                outTransaction.setTransferCounterpartyAccount(destinationAccount);
                outTransaction.setCategory(null);
                outTransaction.setDueDate(request.transferDate());
                outTransaction.setSettlementDate(request.transferDate());
                outTransaction.setExpectedAmount(request.amount());
                outTransaction.setSettledAmount(request.amount());
                outTransaction.setInterestAmount(BigDecimal.ZERO);
                outTransaction.setDiscountAmount(BigDecimal.ZERO);
                outTransaction.setDescription(description);
                outTransaction.setRawDescription(description);
                outTransaction.setClassifiedAt(null);

                FinancialTransaction inTransaction = new FinancialTransaction();

                inTransaction.setOrganization(sourceAccount.getOrganization());
                inTransaction.setAccount(destinationAccount);
                inTransaction.setType(FinancialTransactionType.TRANSFER);
                inTransaction.setSource(FinancialTransactionSource.MANUAL);
                inTransaction.setStatus(FinancialTransactionStatus.SETTLED);
                inTransaction.setTransferDirection(TransferDirection.IN);
                inTransaction.setTransferGroupId(transferGroupId);
                inTransaction.setTransferCounterpartyAccount(sourceAccount);
                inTransaction.setCategory(null);
                inTransaction.setDueDate(request.transferDate());
                inTransaction.setSettlementDate(request.transferDate());
                inTransaction.setExpectedAmount(request.amount());
                inTransaction.setSettledAmount(request.amount());
                inTransaction.setInterestAmount(BigDecimal.ZERO);
                inTransaction.setDiscountAmount(BigDecimal.ZERO);
                inTransaction.setDescription(description);
                inTransaction.setRawDescription(description);
                inTransaction.setClassifiedAt(null);

                FinancialTransaction savedOut = repository.save(outTransaction);
                FinancialTransaction savedIn = repository.save(inTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                savedOut.getId(),
                                AuditAction.CREATE,
                                "Manual account transfer side created. "
                                                + "direction=OUT; "
                                                + "transferGroupId="
                                                + transferGroupId
                                                + "; counterpartyTransactionId="
                                                + savedIn.getId());

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                savedIn.getId(),
                                AuditAction.CREATE,
                                "Manual account transfer side created. "
                                                + "direction=IN; "
                                                + "transferGroupId="
                                                + transferGroupId
                                                + "; counterpartyTransactionId="
                                                + savedOut.getId());

                return List.of(
                                FinancialTransactionMapper.toResponse(savedOut),
                                FinancialTransactionMapper.toResponse(savedIn));
        }

        @Transactional
        public void cancelAccountTransfer(UUID organizationId, UUID transactionId) {
                organizationAccessService.requireFinanceWriteAccess(organizationId);

                FinancialTransaction transaction = repository
                                .findByIdAndOrganizationId(transactionId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Financial transaction not found"));

                if (transaction.getType() != FinancialTransactionType.TRANSFER) {
                        throw new BusinessException("Transaction is not an account transfer");
                }

                if (transaction.getTransferGroupId() == null) {
                        throw new BusinessException("Transfer group not found");
                }

                List<FinancialTransaction> transferTransactions = repository.findAllByOrganizationIdAndTransferGroupId(
                                organizationId,
                                transaction.getTransferGroupId());

                if (transferTransactions.isEmpty()) {
                        throw new BusinessException("No transactions found for this transfer group");
                }

                List<FinancialTransaction> canceledTransactions = new ArrayList<>();

                for (FinancialTransaction transferTransaction : transferTransactions) {
                        if (transferTransaction.getStatus() == FinancialTransactionStatus.CANCELED) {
                                continue;
                        }

                        transferTransaction.setStatus(
                                        FinancialTransactionStatus.CANCELED);

                        canceledTransactions.add(
                                        transferTransaction);
                }

                repository.saveAll(canceledTransactions);

                for (FinancialTransaction canceledTransaction : canceledTransactions) {
                        auditLogService.record(
                                        organizationId,
                                        AuditEntityType.FINANCIAL_TRANSACTION,
                                        canceledTransaction.getId(),
                                        AuditAction.CANCEL,
                                        "Account transfer side canceled. "
                                                        + "transferGroupId="
                                                        + transaction.getTransferGroupId());
                }
        }

        @Transactional(readOnly = true)
        public FinancialTransactionClassificationSuggestionResponse getClassificationSuggestion(
                        UUID organizationId,
                        UUID id) {
                organizationAccessService.requireReadAccess(organizationId);

                FinancialTransaction currentTransaction = findFinancialTransactionById(
                                organizationId,
                                id);

                if (currentTransaction.getStatus() != FinancialTransactionStatus.SETTLED) {
                        return FinancialTransactionClassificationSuggestionResponse.unavailable();
                }

                if (currentTransaction.getType() == FinancialTransactionType.TRANSFER) {
                        return FinancialTransactionClassificationSuggestionResponse.unavailable();
                }

                if (currentTransaction.getCategory() != null) {
                        return FinancialTransactionClassificationSuggestionResponse.unavailable();
                }

                String normalizedRawDescription = normalizeSuggestionText(currentTransaction.getRawDescription());

                if (normalizedRawDescription == null) {
                        return FinancialTransactionClassificationSuggestionResponse.unavailable();
                }

                List<FinancialTransaction> candidates = findMatchingClassificationHistory(
                                organizationId,
                                currentTransaction,
                                normalizedRawDescription);

                if (candidates.isEmpty()) {
                        return FinancialTransactionClassificationSuggestionResponse.unavailable();
                }

                UUID winningCategoryId = findWinningSuggestionCategoryId(
                                candidates);

                if (winningCategoryId == null) {
                        return FinancialTransactionClassificationSuggestionResponse
                                        .unavailable();
                }

                List<FinancialTransaction> categoryMatches = candidates.stream()
                                .filter(transaction -> transaction
                                                .getCategory()
                                                .getId()
                                                .equals(winningCategoryId))
                                .toList();

                FiscalDocumentPolicy suggestedFiscalDocumentPolicy = null;

                String suggestedFiscalDocumentNote = null;

                List<FinancialTransaction> documentPolicyMatches = List.of();

                int documentPolicyAgreementPercent = 0;

                if (currentTransaction.getType() == FinancialTransactionType.EXPENSE) {

                        suggestedFiscalDocumentPolicy = findWinningFiscalDocumentPolicy(
                                        categoryMatches);

                        if (suggestedFiscalDocumentPolicy != null) {

                                FiscalDocumentPolicy winningPolicy = suggestedFiscalDocumentPolicy;

                                documentPolicyMatches = categoryMatches.stream()

                                                .filter(transaction -> transaction
                                                                .getFiscalDocumentPolicy() == winningPolicy)
                                                .toList();

                                documentPolicyAgreementPercent = calculateAgreementPercent(
                                                documentPolicyMatches.size(),
                                                categoryMatches.size());
                        }
                }

                boolean documentPolicyRequiresNote = suggestedFiscalDocumentPolicy == FiscalDocumentPolicy.WAIVED
                                || suggestedFiscalDocumentPolicy == FiscalDocumentPolicy.MISSING;

                if (documentPolicyRequiresNote) {
                        suggestedFiscalDocumentNote = resolveConsensusFiscalDocumentNote(
                                        documentPolicyMatches);
                }

                int documentPolicyHistoryCount = currentTransaction.getType() == FinancialTransactionType.EXPENSE
                                ? categoryMatches.size()
                                : 0;

                boolean documentNoteReliable = !documentPolicyRequiresNote
                                || suggestedFiscalDocumentNote != null;

                int categoryAgreementPercent = calculateAgreementPercent(
                                categoryMatches.size(),
                                candidates.size());

                List<FinancialTransaction> allocationHistory = categoryMatches.stream()
                                .filter(transaction -> buildSuggestionAllocationSignature(transaction) != null)
                                .toList();

                Map<String, Long> allocationSignatureCounts = allocationHistory.stream()
                                .map(this::buildSuggestionAllocationSignature)
                                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));

                long highestAllocationCount = allocationSignatureCounts.values()
                                .stream()
                                .mapToLong(Long::longValue)
                                .max()
                                .orElse(0);

                String winningAllocationSignature = allocationHistory.stream()
                                .map(this::buildSuggestionAllocationSignature)
                                .filter(signature -> allocationSignatureCounts
                                                .getOrDefault(signature, 0L) == highestAllocationCount)
                                .findFirst()
                                .orElse(null);

                List<FinancialTransaction> allocationMatches = winningAllocationSignature == null
                                ? List.of()
                                : allocationHistory.stream()
                                                .filter(transaction -> winningAllocationSignature
                                                                .equals(buildSuggestionAllocationSignature(
                                                                                transaction)))
                                                .toList();

                FinancialTransaction representativeTransaction = !allocationMatches.isEmpty()
                                ? allocationMatches.get(0)
                                : categoryMatches.get(0);

                int allocationAgreementPercent = calculateAgreementPercent(
                                allocationMatches.size(),
                                allocationHistory.size());

                ClassificationSuggestionConfidence confidence = resolveClassificationSuggestionConfidence(
                                currentTransaction.getType(),
                                candidates.size(),
                                categoryAgreementPercent,
                                allocationHistory.size(),
                                allocationAgreementPercent,
                                documentPolicyHistoryCount,
                                documentPolicyAgreementPercent,
                                documentNoteReliable);

                BigDecimal currentAmount = getSuggestionAmount(currentTransaction);

                List<ClassificationSuggestionAllocationResponse> suggestedAllocations = winningAllocationSignature == null
                                ? List.of()
                                : buildSuggestedAllocations(representativeTransaction, currentAmount);

                String suggestedDescription = resolveConsensusDescription(categoryMatches);

                ClassificationSuggestionEvidenceResponse evidence = new ClassificationSuggestionEvidenceResponse(
                                candidates.size(),
                                categoryMatches.size(),
                                categoryAgreementPercent,
                                allocationHistory.size(),
                                allocationMatches.size(),
                                allocationAgreementPercent,
                                candidates.stream().map(FinancialTransaction::getSettlementDate)
                                                .filter(Objects::nonNull)
                                                .toList(),
                                documentPolicyHistoryCount,
                                documentPolicyMatches.size(),
                                documentPolicyAgreementPercent);

                return new FinancialTransactionClassificationSuggestionResponse(
                                true,
                                "HISTORY",
                                representativeTransaction.getId(),
                                currentTransaction.getType(),
                                CategoryMapper.toSummary(representativeTransaction.getCategory()),
                                suggestedDescription,
                                suggestedFiscalDocumentPolicy,
                                suggestedFiscalDocumentNote,
                                suggestedAllocations,
                                confidence,
                                evidence);
        }

        @Transactional(readOnly = true)
        public TransferMatchSuggestionResponse getTransferMatchSuggestion(

                        UUID organizationId,
                        UUID transactionId) {

                organizationAccessService
                                .requireReadAccess(
                                                organizationId);

                FinancialTransaction current = findFinancialTransactionById(
                                organizationId,
                                transactionId);

                if (!isEligibleForTransferMatching(current)) {

                        return TransferMatchSuggestionResponse
                                        .unavailable();
                }

                FinancialTransactionType oppositeType = current.getType() == FinancialTransactionType.EXPENSE

                                ? FinancialTransactionType.INCOME

                                : FinancialTransactionType.EXPENSE;

                TransferDirection suggestedDirection = current.getType() == FinancialTransactionType.EXPENSE

                                ? TransferDirection.OUT

                                : TransferDirection.IN;

                BigDecimal amount = getSuggestionAmount(current);

                LocalDate currentDate = current.getSettlementDate();

                List<TransferMatchCandidateResponse> candidates = repository
                                .findTransferMatchCandidates(
                                                organizationId,
                                                current.getId(),
                                                current.getAccount().getId(),
                                                oppositeType,
                                                amount,
                                                currentDate.minusDays(3),
                                                currentDate.plusDays(3))
                                .stream()
                                .sorted(Comparator.comparingLong(candidate -> Math.abs(
                                                ChronoUnit.DAYS.between(currentDate, candidate.getSettlementDate()))))
                                .limit(5)
                                .map(candidate -> new TransferMatchCandidateResponse(

                                                candidate.getId(),

                                                AccountMapper
                                                                .toSummaryResponse(
                                                                                candidate.getAccount()),

                                                candidate.getSettlementDate(),

                                                getSuggestionAmount(
                                                                candidate),

                                                resolveSuggestionDescription(
                                                                candidate),

                                                Math.abs(
                                                                ChronoUnit.DAYS
                                                                                .between(
                                                                                                currentDate,
                                                                                                candidate
                                                                                                                .getSettlementDate()))))
                                .toList();

                return new TransferMatchSuggestionResponse(
                                !candidates.isEmpty(),
                                suggestedDirection,
                                candidates);
        }

        public List<FinancialTransactionResponse> pairTransferTransactions(

                        UUID organizationId,

                        UUID transactionId,

                        UUID matchingTransactionId) {

                organizationAccessService
                                .requireFinanceWriteAccess(
                                                organizationId);

                FinancialTransaction current = findFinancialTransactionById(
                                organizationId,
                                transactionId);

                FinancialTransaction matching = findFinancialTransactionById(
                                organizationId,
                                matchingTransactionId);

                validateTransferPair(
                                current,
                                matching);

                TransferDirection currentDirection = current.getType() == FinancialTransactionType.EXPENSE

                                ? TransferDirection.OUT

                                : TransferDirection.IN;

                TransferDirection matchingDirection = currentDirection == TransferDirection.OUT

                                ? TransferDirection.IN

                                : TransferDirection.OUT;

                UUID transferGroupId = UUID.randomUUID();

                prepareTransferSide(

                                current,

                                currentDirection,

                                matching.getAccount(),

                                transferGroupId);

                prepareTransferSide(

                                matching,

                                matchingDirection,

                                current.getAccount(),

                                transferGroupId);

                List<FinancialTransaction> saved = repository.saveAll(
                                List.of(
                                                current,
                                                matching));

                auditLogService.record(

                                organizationId,

                                AuditEntityType.FINANCIAL_TRANSACTION,

                                current.getId(),

                                AuditAction.CLASSIFY,

                                "Matched account transfer with transaction "
                                                + matching.getId());

                auditLogService.record(

                                organizationId,

                                AuditEntityType.FINANCIAL_TRANSACTION,

                                matching.getId(),

                                AuditAction.CLASSIFY,

                                "Matched account transfer with transaction "
                                                + current.getId());

                return saved.stream()
                                .map(
                                                FinancialTransactionMapper::toResponse)
                                .toList();
        }

        @Transactional(readOnly = true)
        public TransferMatchSuggestionResponse getDraftTransferMatchSuggestion(
                        UUID organizationId,
                        UUID accountId,
                        TransferDirection direction,
                        LocalDate transferDate,
                        BigDecimal amount) {

                organizationAccessService
                                .requireReadAccess(
                                                organizationId);

                Account account = accountRepository
                                .findByIdAndOrganizationIdAndActiveTrue(
                                                accountId,
                                                organizationId)

                                .orElseThrow(
                                                () -> new ResourceNotFoundException(
                                                                "Account not found"));

                if (account.getType() == AccountType.CREDIT_CARD) {

                        throw new BusinessException(
                                        "Credit card accounts cannot be used in account transfers");
                }

                if (amount == null
                                || amount.compareTo(BigDecimal.ZERO) <= 0) {

                        return TransferMatchSuggestionResponse
                                        .unavailable();
                }

                FinancialTransactionType oppositeType = direction == TransferDirection.OUT
                                ? FinancialTransactionType.INCOME
                                : FinancialTransactionType.EXPENSE;

                List<TransferMatchCandidateResponse> candidates = repository
                                .findDraftTransferMatchCandidates(
                                                organizationId,
                                                accountId,
                                                oppositeType,
                                                amount.abs(),
                                                transferDate.minusDays(3),
                                                transferDate.plusDays(3))
                                .stream()
                                .sorted(Comparator.comparingLong(
                                                candidate -> Math.abs(
                                                                ChronoUnit.DAYS.between(transferDate,
                                                                                candidate.getSettlementDate()))))
                                .limit(5)
                                .map(candidate -> new TransferMatchCandidateResponse(
                                                candidate.getId(),
                                                AccountMapper.toSummaryResponse(candidate.getAccount()),
                                                candidate.getSettlementDate(),
                                                getSuggestionAmount(candidate),
                                                resolveSuggestionDescription(candidate),
                                                Math.abs(ChronoUnit.DAYS.between(transferDate,
                                                                candidate.getSettlementDate()))))
                                .toList();

                return new TransferMatchSuggestionResponse(
                                !candidates.isEmpty(),
                                direction,
                                candidates);
        }

        private TransactionAllocation buildAllocation(
                        UUID organizationId,
                        FinancialTransaction financialTransaction,
                        CreateTransactionAllocationRequest request) {

                Fund fund = fundRepository.findByIdAndOrganizationIdAndActiveTrue(
                                request.fundId(),
                                organizationId)

                                .orElseThrow(() -> new ResourceNotFoundException("Fund not found"));

                Beneficiary sourceParty = resolveFinancialParty(
                                organizationId,
                                request.sourcePartyId(),
                                FinancialPartyRole.INCOME_SOURCE,
                                "Income source");

                UUID recipientPartyId = resolveRecipientPartyId(
                                request.beneficiaryId(),
                                request.recipientPartyId());

                Beneficiary recipientParty = resolveFinancialParty(
                                organizationId,
                                recipientPartyId,
                                FinancialPartyRole.PAYMENT_RECIPIENT,
                                "Payment recipient");

                FinancialCommitment financialCommitment = resolveFinancialCommitment(
                                organizationId,
                                request.financialCommitmentId());

                return TransactionAllocationMapper.createEntity(
                                request,
                                financialTransaction,
                                fund,
                                sourceParty,
                                recipientParty,
                                financialCommitment);
        }

        private void addInitialAllocations(
                        UUID organizationId,
                        FinancialTransaction financialTransaction,
                        List<CreateTransactionAllocationRequest> allocations) {

                if (allocations == null || allocations.isEmpty()) {
                        return;
                }

                for (CreateTransactionAllocationRequest allocationRequest : allocations) {
                        TransactionAllocation allocation = buildAllocation(
                                        organizationId,
                                        financialTransaction,
                                        allocationRequest);

                        validateBasicAllocationRules(allocation);

                        financialTransaction.addAllocation(allocation);
                }
        }

        private void normalizeTransactionStatusAndAmounts(FinancialTransaction transaction) {

                if (transaction.getCategory() != null && transaction.getClassifiedAt() == null) {
                        transaction.setClassifiedAt(LocalDateTime.now());
                }

                if (transaction.getSettlementDate() == null) {
                        transaction.setStatus(FinancialTransactionStatus.PENDING);
                        transaction.setSettledAmount(null);
                        transaction.setInterestAmount(BigDecimal.ZERO);
                        transaction.setDiscountAmount(BigDecimal.ZERO);
                        return;
                }

                transaction.setStatus(FinancialTransactionStatus.SETTLED);

                BigDecimal settled = Objects.requireNonNullElse(
                                transaction.getSettledAmount(),
                                transaction.getExpectedAmount());

                transaction.setSettledAmount(settled);

                BigDecimal difference = settled.subtract(transaction.getExpectedAmount());

                if (difference.compareTo(BigDecimal.ZERO) > 0) {
                        transaction.setInterestAmount(difference);
                        transaction.setDiscountAmount(BigDecimal.ZERO);
                } else if (difference.compareTo(BigDecimal.ZERO) < 0) {
                        transaction.setDiscountAmount(difference.abs());
                        transaction.setInterestAmount(BigDecimal.ZERO);
                } else {
                        transaction.setInterestAmount(BigDecimal.ZERO);
                        transaction.setDiscountAmount(BigDecimal.ZERO);
                }
        }

        private void validateAllocationRules(TransactionAllocation allocation) {

                validateBasicAllocationRules(allocation);

                BigDecimal allocatedAmount = allocationRepository
                                .sumAmountByFinancialTransactionId(allocation.getFinancialTransaction().getId());

                BigDecimal newTotal = allocatedAmount.add(allocation.getAmount().abs());

                if (newTotal.compareTo(allocation.getFinancialTransaction().getSettledAmount().abs()) > 0) {
                        throw new BusinessException("Allocated amount exceeds transaction amount");
                }
        }

        private void validateBasicAllocationRules(TransactionAllocation allocation) {
                validateBasicAllocationRules(allocation, false);
        }

        private void validateBasicAllocationRules(
                        TransactionAllocation allocation, boolean allowInactiveCurrentCommitment) {

                FinancialTransaction transaction = allocation.getFinancialTransaction();

                if (transaction.getType() == FinancialTransactionType.TRANSFER) {
                        throw new BusinessException("Transfer transactions cannot have allocations");
                }

                if (allocation.getAmount().abs().compareTo(BigDecimal.ZERO) <= 0) {
                        throw new BusinessException("Amount must be greater than zero");
                }

                if (transaction.getStatus() != FinancialTransactionStatus.SETTLED) {
                        throw new BusinessException("Only settled transactions can receive allocations");
                }

                validateAllocationParties(allocation);
                validateAllocationCommitment(allocation, allowInactiveCurrentCommitment);
        }

        private void validateAllocationCommitment(TransactionAllocation allocation,
                        boolean allowInactiveCurrentCommitment) {

                FinancialCommitment commitment = allocation.getFinancialCommitment();

                if (commitment == null) {
                        return;
                }

                if (!allowInactiveCurrentCommitment && !Boolean.TRUE.equals(commitment.getActive())) {
                        throw new BusinessException("Inactive financial commitments cannot receive new allocations");
                }

                FinancialTransactionType transactionType = allocation.getFinancialTransaction().getType();

                FinancialCommitmentDirection expectedDirection = transactionType == FinancialTransactionType.INCOME
                                ? FinancialCommitmentDirection.RECEIVABLE
                                : FinancialCommitmentDirection.PAYABLE;

                if (commitment.getDirection() != expectedDirection) {
                        throw new BusinessException(
                                        "Financial commitment direction does not match the transaction type");
                }

                LocalDate referenceMonth = allocation.getReferenceMonth();

                if (referenceMonth == null) {
                        throw new BusinessException(
                                        "Reference month is required when linking an allocation to a commitment");
                }

                if (referenceMonth.getDayOfMonth() != 1) {
                        throw new BusinessException("Reference month must use the first day of the month");
                }

                YearMonth reference = YearMonth.from(referenceMonth);

                YearMonth start = YearMonth.from(commitment.getStartDate());

                YearMonth end = commitment.getEndDate() != null ? YearMonth.from(commitment.getEndDate()) : null;

                if (commitment.getRecurrence() == FinancialCommitmentRecurrence.ONE_TIME) {

                        if (!reference.equals(start)) {

                                throw new BusinessException(
                                                "One-time commitments must use the commitment month as reference");
                        }

                } else if (reference.isBefore(start)
                                || (end != null
                                                && reference.isAfter(end))) {

                        throw new BusinessException(
                                        "Reference month is outside the commitment period");
                }

                if (transactionType == FinancialTransactionType.INCOME) {

                        validateReceivableCommitmentParties(allocation, commitment);

                        return;
                }

                validatePayableCommitmentParties(allocation, commitment);
        }

        private void validateReceivableCommitmentParties(TransactionAllocation allocation,
                        FinancialCommitment commitment) {

                Beneficiary sourceParty = allocation.getSourceParty();

                if (sourceParty == null || !sourceParty.getId().equals(commitment.getParty().getId())) {
                        throw new BusinessException("Income source does not match the commitment party");
                }

                Beneficiary expectedRecipient = commitment.getDesignatedRecipient();

                Beneficiary actualRecipient = allocation.getRecipientParty();

                if (expectedRecipient == null && actualRecipient != null) {
                        throw new BusinessException(
                                        "A general receivable commitment cannot be linked to an individually designated allocation");
                }

                if (expectedRecipient != null && (actualRecipient == null || !expectedRecipient
                                .getId()
                                .equals(actualRecipient.getId()))) {

                        throw new BusinessException("Allocation recipient does not match the commitment designation");
                }
        }

        private void validatePayableCommitmentParties(
                        TransactionAllocation allocation,
                        FinancialCommitment commitment) {

                Beneficiary recipientParty = allocation.getRecipientParty();

                if (recipientParty == null || !recipientParty.getId().equals(commitment.getParty().getId())) {
                        throw new BusinessException("Payment recipient does not match the commitment party");
                }
        }

        private void validateAllocationParties(TransactionAllocation allocation) {

                FinancialTransactionType transactionType = allocation.getFinancialTransaction().getType();

                Beneficiary sourceParty = allocation.getSourceParty();

                Beneficiary recipientParty = allocation.getRecipientParty();

                if (sourceParty != null && transactionType != FinancialTransactionType.INCOME) {
                        throw new BusinessException("Only income allocations can have an income source");
                }

                if (sourceParty != null && !sourceParty.getRoles().contains(FinancialPartyRole.INCOME_SOURCE)) {
                        throw new BusinessException("Financial party cannot be used as an income source");
                }

                if (recipientParty != null
                                && !recipientParty.getRoles().contains(FinancialPartyRole.PAYMENT_RECIPIENT)) {
                        throw new BusinessException("Financial party cannot be used as a payment recipient");
                }
        }

        private void validateTotalAllocatedAmount(FinancialTransaction transaction) {

                if (transaction.getAllocations() == null || transaction.getAllocations().isEmpty()) {
                        return;
                }

                if (transaction.getStatus() != FinancialTransactionStatus.SETTLED) {
                        throw new BusinessException("Only settled transactions can have allocations");
                }

                BigDecimal totalAllocated = transaction.getAllocations().stream()
                                .map(TransactionAllocation::getAmount)
                                .map(BigDecimal::abs)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                BigDecimal transactionAmount = transaction.getSettledAmount().abs();

                if (totalAllocated.compareTo(transactionAmount) > 0) {
                        throw new BusinessException("Allocated amount exceeds transaction amount");
                }
        }

        private void validateCategoryMatchesTransactionType(
                        FinancialTransactionType transactionType,
                        Category category) {

                if (category == null) {
                        return;
                }

                if (transactionType == FinancialTransactionType.TRANSFER) {
                        throw new BusinessException("Transfer transactions cannot have category");
                }

                if (category.getType().name().equals(transactionType.name())) {
                        return;
                }

                throw new BusinessException("Category type must match transaction type");
        }

        private void validateTypeChangeAllowed(
                        FinancialTransaction transaction,
                        FinancialTransactionType newType) {

                if (newType == transaction.getType()) {
                        return;
                }

                if (transaction.getAllocations() != null && !transaction.getAllocations().isEmpty()) {
                        throw new BusinessException("Transaction type cannot be changed when allocations exist");
                }
        }

        private void validateSettlementRemovalAllowed(
                        FinancialTransaction transaction,
                        UpdateFinancialTransactionRequest request) {

                boolean isSettled = transaction.getStatus() == FinancialTransactionStatus.SETTLED;

                boolean isRemovingSettlement = request.settlementDate() == null
                                && request.settledAmount() == null;

                boolean hasAllocations = transaction.getAllocations() != null
                                && !transaction.getAllocations().isEmpty();

                if (isSettled && isRemovingSettlement && hasAllocations) {
                        throw new BusinessException(
                                        "Cannot remove settlement from a transaction that has allocations");
                }
        }

        private void addDefaultFundAllocationIfNeeded(
                        UUID organizationId,
                        FinancialTransaction financialTransaction) {
                if (financialTransaction.getType() == FinancialTransactionType.TRANSFER) {
                        return;
                }

                if (financialTransaction.getStatus() != FinancialTransactionStatus.SETTLED) {
                        return;
                }

                if (financialTransaction.getCategory() == null) {
                        return;
                }

                if (financialTransaction.getSettledAmount() == null) {
                        return;
                }

                if (financialTransaction.getAllocations() != null
                                && !financialTransaction.getAllocations().isEmpty()) {
                        return;
                }

                Fund defaultFund = organizationSettingsRepository.findByOrganizationId(organizationId)
                                .map(settings -> settings.getDefaultFund())
                                .orElse(null);

                if (defaultFund == null) {
                        return;
                }

                CreateTransactionAllocationRequest allocationRequest = new CreateTransactionAllocationRequest(
                                defaultFund.getId(),
                                null,
                                financialTransaction.getSettledAmount().abs(),
                                financialTransaction.getSettlementDate().withDayOfMonth(1));

                TransactionAllocation allocation = buildAllocation(
                                organizationId,
                                financialTransaction,
                                allocationRequest);

                validateBasicAllocationRules(allocation);

                financialTransaction.addAllocation(allocation);
        }

        private OrganizationSettings getOrganizationSettings(UUID organizationId) {
                return organizationSettingsRepository.findByOrganizationId(organizationId)
                                .orElse(null);
        }

        private void validateFundNegativePolicy(
                        UUID organizationId,
                        UUID currentTransactionId,
                        Map<UUID, BigDecimal> oldImpactByFund,
                        Map<UUID, BigDecimal> newImpactByFund) {

                OrganizationSettings settings = getOrganizationSettings(organizationId);

                if (settings == null || settings.isAllowNegativeFunds()) {
                        return;
                }

                Map<UUID, BigDecimal> allImpactedFunds = new HashMap<>();

                oldImpactByFund.forEach(
                                (fundId, amount) -> allImpactedFunds.merge(fundId, BigDecimal.ZERO, BigDecimal::add));

                newImpactByFund.forEach(
                                (fundId, amount) -> allImpactedFunds.merge(fundId, BigDecimal.ZERO, BigDecimal::add));

                for (UUID fundId : allImpactedFunds.keySet()) {
                        Fund fund = fundRepository
                                        .findByIdAndOrganizationIdAndActiveTrue(fundId, organizationId)
                                        .orElseThrow(() -> new ResourceNotFoundException("Fund not found"));

                        BigDecimal currentBalance = calculateCurrentFundBalance(
                                        organizationId,
                                        fund,
                                        currentTransactionId);

                        BigDecimal newImpact = newImpactByFund.getOrDefault(
                                        fundId,
                                        BigDecimal.ZERO);

                        BigDecimal projectedBalance = currentBalance.add(newImpact);

                        boolean fundWasAlreadyNegative = currentBalance.compareTo(BigDecimal.ZERO) < 0;

                        boolean projectedIsNegative = projectedBalance.compareTo(BigDecimal.ZERO) < 0;

                        boolean gotWorse = projectedBalance.compareTo(currentBalance) < 0;

                        if (!fundWasAlreadyNegative && projectedIsNegative) {
                                throw new BusinessException(
                                                "A alocação deixaria o fundo '" + fund.getName() + "' negativo.");
                        }

                        if (fundWasAlreadyNegative && gotWorse) {
                                throw new BusinessException(
                                                "O fundo '" + fund.getName()
                                                                + "' já está negativo e esta operação pioraria o saldo.");
                        }
                }
        }

        private Map<UUID, BigDecimal> toImpactByFund(List<TransactionAllocation> allocations) {
                if (allocations == null || allocations.isEmpty()) {
                        return Map.of();
                }

                return allocations.stream()
                                .collect(Collectors.groupingBy(
                                                allocation -> allocation.getFund().getId(),
                                                Collectors.mapping(
                                                                TransactionAllocation::getAmount,
                                                                Collectors.reducing(BigDecimal.ZERO,
                                                                                BigDecimal::add))));
        }

        private Map<UUID, BigDecimal> singleImpact(TransactionAllocation allocation) {
                return Map.of(
                                allocation.getFund().getId(),
                                allocation.getAmount());
        }

        private BigDecimal calculateCurrentFundBalance(
                        UUID organizationId,
                        Fund fund,
                        UUID excludedTransactionId) {

                BigDecimal allocationsSum = excludedTransactionId != null
                                ? allocationRepository.sumAmountByFundIdExcludingTransaction(
                                                organizationId,
                                                fund.getId(),
                                                excludedTransactionId)
                                : allocationRepository.sumAmountByFundId(
                                                organizationId,
                                                fund.getId());

                BigDecimal transferSum = fundTransferRepository.sumNetAmountByFundId(
                                organizationId,
                                fund.getId());

                return fund.getInitialBalance()
                                .add(allocationsSum)
                                .add(transferSum);
        }

        private FinancialTransactionResponse classifyAsTransfer(
                        UUID organizationId,
                        FinancialTransaction financialTransaction,
                        ClassifyFinancialTransactionRequest request) {

                if (request.transferDirection() == null) {
                        throw new BusinessException("Transfer direction is required");
                }

                if (request.transferCounterpartyAccountId() == null) {
                        throw new BusinessException("Transfer counterparty account is required");
                }

                if (financialTransaction.getAccount().getId().equals(request.transferCounterpartyAccountId())) {
                        throw new BusinessException(
                                        "Transfer counterparty account must be different from transaction account");
                }

                Account counterpartyAccount = accountRepository
                                .findByIdAndOrganizationIdAndActiveTrue(
                                                request.transferCounterpartyAccountId(),
                                                organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException(
                                                "Transfer counterparty account not found"));

                if (counterpartyAccount.getType() == AccountType.CREDIT_CARD) {
                        throw new BusinessException("Credit card accounts cannot be used in account transfers");
                }

                classificationSnapshotService.captureIfEligible(financialTransaction);

                Map<UUID, BigDecimal> oldImpactByFund = toImpactByFund(
                                financialTransaction.getAllocations());

                financialTransaction.setType(FinancialTransactionType.TRANSFER);
                financialTransaction.setCategory(null);

                financialTransaction.setFiscalDocumentPolicy(FiscalDocumentPolicy.CATEGORY);
                financialTransaction.setFiscalDocumentNote(null);

                financialTransaction.setTransferDirection(request.transferDirection());
                financialTransaction.setTransferCounterpartyAccount(counterpartyAccount);

                if (financialTransaction.getTransferGroupId() == null) {
                        financialTransaction.setTransferGroupId(UUID.randomUUID());
                }

                LocalDate settlementDate = request.settlementDate();

                financialTransaction.setDueDate(
                                request.dueDate() != null ? request.dueDate() : settlementDate);
                financialTransaction.setSettlementDate(settlementDate);

                BigDecimal amount = Objects.requireNonNullElse(
                                request.settledAmount(),
                                Objects.requireNonNullElse(
                                                request.expectedAmount(),
                                                financialTransaction.getSettledAmount() != null
                                                                ? financialTransaction.getSettledAmount()
                                                                : financialTransaction.getExpectedAmount()));

                financialTransaction.setExpectedAmount(amount.abs());
                financialTransaction.setSettledAmount(amount.abs());

                if (request.description() != null) {
                        financialTransaction.setDescription(request.description());
                }

                financialTransaction.setDocumentNumber(request.documentNumber());
                financialTransaction.setClassifiedAt(LocalDateTime.now());

                financialTransaction.getAllocations().clear();

                normalizeTransactionStatusAndAmounts(financialTransaction);

                validateFundNegativePolicy(
                                organizationId,
                                financialTransaction.getId(),
                                oldImpactByFund,
                                Map.of());

                FinancialTransaction savedTransaction = repository.save(financialTransaction);

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                financialTransaction.getId(),
                                AuditAction.CLASSIFY,
                                "Financial transaction classified as transfer");

                return FinancialTransactionMapper.toResponse(savedTransaction);
        }

        private String normalizeSuggestionText(String value) {

                if (value == null || value.isBlank()) {
                        return null;
                }

                String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)

                                .replaceAll("\\p{M}", "")

                                .toLowerCase(Locale.ROOT)

                                .replaceAll("\\b\\d{1,2}[./-]\\d{1,2}(?:[./-]\\d{2,4})?\\b", " ")

                                .replaceAll("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b", " ")

                                .replaceAll("[^a-z0-9]+", " ")

                                .replaceAll("\\s+", " ")

                                .trim();

                return normalized.isBlank() ? null : normalized;
        }

        private BigDecimal getSuggestionAmount(FinancialTransaction transaction) {
                BigDecimal amount = transaction.getSettledAmount() != null
                                ? transaction.getSettledAmount()
                                : transaction.getExpectedAmount();

                return amount.abs();
        }

        private Beneficiary resolveSuggestedFinancialParty(Beneficiary financialParty,
                        FinancialPartyRole requiredRole) {

                if (financialParty == null) {
                        return null;
                }

                if (!financialParty.isActive()) {
                        return null;
                }

                if (financialParty.getRoles() == null || !financialParty.getRoles().contains(requiredRole)) {
                        return null;
                }

                return financialParty;
        }

        private ClassificationSuggestionAllocationResponse buildSuggestedAllocationResponse(
                        TransactionAllocation allocation,
                        BigDecimal suggestedAmount) {

                Beneficiary sourceParty = null;

                if (allocation.getFinancialTransaction().getType() == FinancialTransactionType.INCOME) {

                        sourceParty = resolveSuggestedFinancialParty(
                                        allocation.getSourceParty(),
                                        FinancialPartyRole.INCOME_SOURCE);
                }

                Beneficiary recipientParty = resolveSuggestedFinancialParty(
                                allocation.getRecipientParty(),
                                FinancialPartyRole.PAYMENT_RECIPIENT);

                return new ClassificationSuggestionAllocationResponse(
                                FundMapper.toSummaryResponse(allocation.getFund()),
                                recipientParty != null ? BeneficiaryMapper.toSummaryResponse(recipientParty) : null,
                                BeneficiaryMapper.toFinancialPartySummaryResponse(sourceParty),
                                BeneficiaryMapper.toFinancialPartySummaryResponse(recipientParty),
                                suggestedAmount,
                                allocation.getReferenceMonth(),
                                "HISTORY");
        }

        private List<ClassificationSuggestionAllocationResponse> buildSuggestedAllocations(
                        FinancialTransaction baseTransaction,
                        BigDecimal currentAmount) {

                if (baseTransaction.getAllocations() == null
                                || baseTransaction.getAllocations().isEmpty()
                                || currentAmount == null
                                || currentAmount.compareTo(BigDecimal.ZERO) <= 0) {
                        return List.of();
                }

                List<TransactionAllocation> baseAllocations = baseTransaction.getAllocations()
                                .stream()
                                .filter(allocation -> allocation.getFund() != null)
                                .toList();

                if (baseAllocations.isEmpty()) {
                        return List.of();
                }

                if (baseAllocations.size() == 1) {
                        TransactionAllocation allocation = baseAllocations.get(0);
                        return List.of(buildSuggestedAllocationResponse(allocation, currentAmount));
                }

                BigDecimal previousTotal = baseAllocations.stream()
                                .map(TransactionAllocation::getAmount)
                                .map(BigDecimal::abs)
                                .reduce(BigDecimal.ZERO, BigDecimal::add);

                if (previousTotal.compareTo(BigDecimal.ZERO) <= 0) {
                        return List.of();
                }

                List<ClassificationSuggestionAllocationResponse> suggestions = new java.util.ArrayList<>();

                BigDecimal remainingAmount = currentAmount;

                for (int index = 0; index < baseAllocations.size(); index++) {
                        TransactionAllocation allocation = baseAllocations.get(index);

                        BigDecimal suggestedAmount;

                        boolean isLast = index == baseAllocations.size() - 1;

                        if (isLast) {
                                suggestedAmount = remainingAmount;
                        } else {
                                suggestedAmount = allocation.getAmount()
                                                .abs()
                                                .multiply(currentAmount)
                                                .divide(previousTotal, 2, RoundingMode.HALF_UP);

                                remainingAmount = remainingAmount.subtract(suggestedAmount);
                        }

                        if (suggestedAmount.compareTo(BigDecimal.ZERO) <= 0) {
                                continue;
                        }

                        suggestions.add(buildSuggestedAllocationResponse(allocation, suggestedAmount));
                }

                return suggestions;
        }

        private boolean isEligibleForTransferMatching(FinancialTransaction transaction) {

                if (transaction.isTechnicalMovement()) {
                        return false;
                }

                if (transaction.getStatus() != FinancialTransactionStatus.SETTLED) {
                        return false;
                }

                if (transaction.getAccount().getType() == AccountType.CREDIT_CARD) {

                        return false;
                }

                if (transaction.getType() != FinancialTransactionType.INCOME
                                && transaction.getType() != FinancialTransactionType.EXPENSE) {

                        return false;
                }

                if (transaction.getCategory() != null) {
                        return false;
                }

                if (transaction.getSettlementDate() == null) {
                        return false;
                }

                return transaction.getAllocations() == null
                                || transaction.getAllocations().isEmpty();
        }

        private String resolveSuggestionDescription(
                        FinancialTransaction transaction) {

                if (transaction.getDescription() != null
                                && !transaction
                                                .getDescription()
                                                .isBlank()) {

                        return transaction
                                        .getDescription()
                                        .trim();
                }

                if (transaction.getRawDescription() != null
                                && !transaction
                                                .getRawDescription()
                                                .isBlank()) {

                        return transaction
                                        .getRawDescription()
                                        .trim();
                }

                return "Transferência sem descrição";
        }

        private void validateTransferPair(

                        FinancialTransaction current,

                        FinancialTransaction matching) {

                if (current.getId().equals(
                                matching.getId())) {

                        throw new BusinessException(
                                        "A transaction cannot be paired with itself");
                }

                if (!isEligibleForTransferMatching(current)
                                || !isEligibleForTransferMatching(
                                                matching)) {

                        throw new BusinessException(
                                        "Both transactions must be settled and unclassified");
                }

                if (current.getAccount().getId().equals(
                                matching.getAccount().getId())) {

                        throw new BusinessException(
                                        "Transfer transactions must belong to different accounts");
                }

                boolean oppositeTypes = current.getType() == FinancialTransactionType.EXPENSE
                                && matching.getType() == FinancialTransactionType.INCOME

                                || current.getType() == FinancialTransactionType.INCOME
                                                && matching.getType() == FinancialTransactionType.EXPENSE;

                if (!oppositeTypes) {

                        throw new BusinessException(
                                        "Transfer transactions must have opposite movements");
                }

                BigDecimal currentAmount = getSuggestionAmount(current);

                BigDecimal matchingAmount = getSuggestionAmount(matching);

                if (currentAmount.compareTo(
                                matchingAmount) != 0) {

                        throw new BusinessException(
                                        "Transfer transaction amounts must match");
                }

                long dateDistance = Math.abs(
                                ChronoUnit.DAYS.between(

                                                current.getSettlementDate(),

                                                matching.getSettlementDate()));

                if (dateDistance > 3) {

                        throw new BusinessException(
                                        "Transfer transaction dates are too far apart");
                }
        }

        private void prepareTransferSide(

                        FinancialTransaction transaction,

                        TransferDirection direction,

                        Account counterpartyAccount,

                        UUID transferGroupId) {

                classificationSnapshotService.captureIfEligible(transaction);

                BigDecimal amount = getSuggestionAmount(
                                transaction);

                transaction.setType(
                                FinancialTransactionType.TRANSFER);

                transaction.setCategory(null);

                transaction.getAllocations().clear();

                transaction.setTransferDirection(
                                direction);

                transaction.setTransferCounterpartyAccount(
                                counterpartyAccount);

                transaction.setTransferGroupId(
                                transferGroupId);

                transaction.setExpectedAmount(
                                amount);

                transaction.setSettledAmount(
                                amount);

                transaction.setFiscalDocumentPolicy(
                                FiscalDocumentPolicy.CATEGORY);

                transaction.setFiscalDocumentNote(null);

                transaction.setClassifiedAt(
                                LocalDateTime.now());
        }

        private List<FinancialTransactionResponse> createAndPairManualTransfer(
                        UUID organizationId,
                        CreateAccountTransferRequest request,
                        Account sourceAccount,
                        Account destinationAccount) {

                FinancialTransaction matchingTransaction = repository
                                .findByIdAndOrganizationId(
                                                request.matchingTransactionId(),
                                                organizationId)

                                .orElseThrow(() -> new ResourceNotFoundException("Matching transaction not found"));

                if (!isEligibleForTransferMatching(matchingTransaction)) {

                        throw new BusinessException("Matching transaction is no longer available");
                }

                BigDecimal amount = request.amount().abs();

                if (getSuggestionAmount(matchingTransaction).compareTo(amount) != 0) {
                        throw new BusinessException(
                                        "Matching transaction amount is different");
                }

                long dateDistance = Math.abs(
                                ChronoUnit.DAYS.between(
                                                request.transferDate(),
                                                matchingTransaction.getSettlementDate()));

                if (dateDistance > 3) {
                        throw new BusinessException("Matching transaction date is too far from the transfer date");
                }

                UUID transferGroupId = UUID.randomUUID();
                FinancialTransaction outTransaction;
                FinancialTransaction inTransaction;

                /*
                 * O usuário está criando a saída.
                 * A entrada já veio no extrato da conta destino.
                 */
                if (matchingTransaction
                                .getAccount()
                                .getId()
                                .equals(destinationAccount.getId())

                                && matchingTransaction.getType() == FinancialTransactionType.INCOME) {

                        outTransaction = buildManualTransferSide(
                                        sourceAccount,
                                        destinationAccount,
                                        TransferDirection.OUT,
                                        transferGroupId,
                                        request);

                        prepareTransferSide(
                                        matchingTransaction,
                                        TransferDirection.IN,
                                        sourceAccount,
                                        transferGroupId);

                        inTransaction = matchingTransaction;

                        /*
                         * O usuário está criando a entrada.
                         * A saída já veio no extrato da conta origem.
                         */
                } else if (matchingTransaction
                                .getAccount()
                                .getId()
                                .equals(sourceAccount.getId())
                                && matchingTransaction.getType() == FinancialTransactionType.EXPENSE) {

                        prepareTransferSide(
                                        matchingTransaction,
                                        TransferDirection.OUT,
                                        destinationAccount,
                                        transferGroupId);

                        outTransaction = matchingTransaction;

                        inTransaction = buildManualTransferSide(
                                        destinationAccount,
                                        sourceAccount,
                                        TransferDirection.IN,
                                        transferGroupId,
                                        request);

                } else {
                        throw new BusinessException(
                                        "Matching transaction does not belong to the expected account or direction");
                }

                FinancialTransaction createdTransaction = matchingTransaction == outTransaction
                                ? inTransaction
                                : outTransaction;

                repository.saveAll(List.of(outTransaction, inTransaction));

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                createdTransaction.getId(),
                                AuditAction.CREATE,
                                "Manual transfer side created and paired. "
                                                + "transferGroupId="
                                                + transferGroupId
                                                + "; matchingTransactionId="
                                                + matchingTransaction.getId());

                auditLogService.record(
                                organizationId,
                                AuditEntityType.FINANCIAL_TRANSACTION,
                                matchingTransaction.getId(),
                                AuditAction.CLASSIFY,
                                "Existing transaction classified as account transfer. "
                                                + "transferGroupId="
                                                + transferGroupId
                                                + "; createdTransactionId="
                                                + createdTransaction.getId());

                return List.of(
                                FinancialTransactionMapper.toResponse(outTransaction),
                                FinancialTransactionMapper.toResponse(inTransaction));
        }

        private FinancialTransaction buildManualTransferSide(
                        Account account,
                        Account counterpartyAccount,
                        TransferDirection direction,
                        UUID transferGroupId,
                        CreateAccountTransferRequest request) {

                String description = request.description() != null
                                && !request.description().isBlank()
                                                ? request.description().trim()
                                                : "Transferência entre contas";

                BigDecimal amount = request.amount().abs();

                FinancialTransaction transaction = new FinancialTransaction();

                transaction.setOrganization(account.getOrganization());
                transaction.setAccount(account);
                transaction.setType(FinancialTransactionType.TRANSFER);
                transaction.setSource(FinancialTransactionSource.MANUAL);
                transaction.setStatus(FinancialTransactionStatus.SETTLED);
                transaction.setTransferDirection(direction);
                transaction.setTransferGroupId(transferGroupId);
                transaction.setTransferCounterpartyAccount(counterpartyAccount);
                transaction.setCategory(null);
                transaction.setDueDate(request.transferDate());
                transaction.setSettlementDate(request.transferDate());
                transaction.setExpectedAmount(amount);
                transaction.setSettledAmount(amount);
                transaction.setInterestAmount(BigDecimal.ZERO);
                transaction.setDiscountAmount(BigDecimal.ZERO);
                transaction.setDescription(description);
                transaction.setRawDescription(description);
                transaction.setFiscalDocumentPolicy(FiscalDocumentPolicy.CATEGORY);
                transaction.setFiscalDocumentNote(null);
                transaction.setClassifiedAt(LocalDateTime.now());

                return transaction;
        }

        private boolean hasCompatibleTransferMovement(
                        UUID organizationId,
                        Account sourceAccount,
                        Account destinationAccount,
                        LocalDate transferDate,
                        BigDecimal amount) {

                LocalDate startDate = transferDate.minusDays(3);

                LocalDate endDate = transferDate.plusDays(3);

                BigDecimal normalizedAmount = amount.abs();

                /*
                 * Entrada já importada na conta de destino.
                 */
                boolean hasDestinationIncome = repository
                                .findDraftTransferMatchCandidates(
                                                organizationId,
                                                sourceAccount.getId(),
                                                FinancialTransactionType.INCOME,
                                                normalizedAmount,
                                                startDate,
                                                endDate)
                                .stream()
                                .anyMatch(candidate -> candidate.getAccount()
                                                .getId()
                                                .equals(
                                                                destinationAccount
                                                                                .getId()));

                if (hasDestinationIncome) {
                        return true;
                }

                /*
                 * Saída já importada na conta de origem.
                 */
                return repository
                                .findDraftTransferMatchCandidates(
                                                organizationId,
                                                destinationAccount.getId(),
                                                FinancialTransactionType.EXPENSE,
                                                normalizedAmount,
                                                startDate,
                                                endDate)
                                .stream()
                                .anyMatch(candidate -> candidate.getAccount()
                                                .getId()
                                                .equals(sourceAccount.getId()));
        }

        private Beneficiary resolveFinancialParty(
                        UUID organizationId,
                        UUID financialPartyId,
                        FinancialPartyRole requiredRole,
                        String fieldName) {

                if (financialPartyId == null) {
                        return null;
                }

                Beneficiary financialParty = beneficiaryRepository
                                .findByIdAndOrganizationIdAndActiveTrue(financialPartyId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException(fieldName + " not found"));

                if (!financialParty.getRoles().contains(requiredRole)) {
                        throw new BusinessException(fieldName + " does not have the required financial role");
                }

                return financialParty;
        }

        private UUID resolveRecipientPartyId(UUID legacyBeneficiaryId, UUID recipientPartyId) {

                if (legacyBeneficiaryId != null && recipientPartyId != null
                                && !legacyBeneficiaryId.equals(recipientPartyId)) {
                        throw new BusinessException(
                                        "beneficiaryId and recipientPartyId must reference the same financial party");
                }

                return recipientPartyId != null ? recipientPartyId : legacyBeneficiaryId;
        }

        private FinancialCommitment resolveFinancialCommitment(UUID organizationId, UUID financialCommitmentId) {

                if (financialCommitmentId == null) {
                        return null;
                }

                return financialCommitmentRepository.findByIdAndOrganizationId(financialCommitmentId, organizationId)
                                .orElseThrow(() -> new ResourceNotFoundException("Financial commitment not found"));
        }

        private FinancialCommitment resolveUpdatedFinancialCommitment(
                        UUID organizationId,
                        FinancialCommitment currentCommitment,
                        UpdateTransactionAllocationRequest request) {

                if (Boolean.TRUE.equals(request.clearFinancialCommitment())) {

                        if (request.financialCommitmentId() != null) {
                                throw new BusinessException(
                                                "Cannot set and clear a financial commitment at the same time");
                        }

                        return null;
                }

                if (request.financialCommitmentId() != null) {
                        return resolveFinancialCommitment(organizationId, request.financialCommitmentId());
                }

                return currentCommitment;
        }

        private int calculateAgreementPercent(long matchingCount, long totalCount) {

                if (totalCount <= 0) {
                        return 0;
                }

                return (int) Math.round(matchingCount * 100.0 / totalCount);
        }

        private UUID findWinningSuggestionCategoryId(List<FinancialTransaction> candidates) {

                Map<UUID, Long> categoryCounts = candidates.stream()
                                .collect(Collectors.groupingBy(transaction -> transaction
                                                .getCategory().getId(),
                                                Collectors.counting()));

                long highestCount = categoryCounts.values()
                                .stream()
                                .mapToLong(Long::longValue)
                                .max()
                                .orElse(0);

                return candidates.stream()
                                .map(transaction -> transaction.getCategory().getId())
                                .filter(categoryId -> categoryCounts.getOrDefault(categoryId,
                                                0L) == highestCount)
                                .findFirst()
                                .orElse(null);
        }

        private String buildSuggestionAllocationSignature(
                        FinancialTransaction transaction) {

                if (transaction.getAllocations() == null
                                || transaction.getAllocations().isEmpty()) {

                        return null;
                }

                BigDecimal transactionAmount = getSuggestionAmount(
                                transaction);

                if (transactionAmount.compareTo(
                                BigDecimal.ZERO) <= 0) {

                        return null;
                }

                List<String> parts = transaction.getAllocations()
                                .stream()
                                .filter(allocation -> allocation.getFund() != null
                                                && allocation.getAmount() != null
                                                && allocation.getAmount()
                                                                .abs()
                                                                .compareTo(BigDecimal.ZERO) > 0)
                                .map(allocation -> {
                                        String fundId = allocation.getFund()
                                                        .getId()
                                                        .toString();

                                        String sourcePartyId = allocation.getSourceParty() != null
                                                        ? allocation.getSourceParty()
                                                                        .getId()
                                                                        .toString()
                                                        : "-";

                                        String recipientPartyId = allocation.getRecipientParty() != null
                                                        ? allocation
                                                                        .getRecipientParty()
                                                                        .getId()
                                                                        .toString()
                                                        : "-";

                                        BigDecimal proportion = allocation.getAmount()
                                                        .abs()
                                                        .divide(transactionAmount, 4, RoundingMode.HALF_UP);

                                        return String.join(
                                                        "|",
                                                        fundId,
                                                        sourcePartyId,
                                                        recipientPartyId,
                                                        proportion.toPlainString());
                                })
                                .sorted()
                                .toList();

                if (parts.isEmpty()) {
                        return null;
                }

                return String.join(";", parts);
        }

        private String resolveConsensusDescription(List<FinancialTransaction> candidates) {

                Map<String, Long> descriptionCounts = candidates.stream()
                                .map(FinancialTransaction::getDescription)
                                .map(this::normalizeSuggestionText)
                                .filter(Objects::nonNull)
                                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));

                if (descriptionCounts.isEmpty()) {
                        return null;
                }

                long highestCount = descriptionCounts.values()
                                .stream()
                                .mapToLong(Long::longValue)
                                .max()
                                .orElse(0);

                String winningKey = candidates.stream()
                                .map(FinancialTransaction::getDescription)
                                .map(this::normalizeSuggestionText)
                                .filter(Objects::nonNull)
                                .filter(description -> descriptionCounts
                                                .getOrDefault(
                                                                description,
                                                                0L) == highestCount)
                                .findFirst()
                                .orElse(null);

                if (winningKey == null) {
                        return null;
                }

                int agreement = calculateAgreementPercent(
                                highestCount,
                                candidates.size());

                if (agreement < 60) {
                        return null;
                }

                return candidates.stream()
                                .map(FinancialTransaction::getDescription)
                                .filter(Objects::nonNull)
                                .map(String::trim)
                                .filter(description -> !description.isBlank())
                                .filter(description -> winningKey.equals(normalizeSuggestionText(description)))
                                .findFirst()
                                .orElse(null);
        }

        private ClassificationSuggestionConfidence resolveClassificationSuggestionConfidence(
                        FinancialTransactionType type,
                        int historyCount,
                        int categoryAgreementPercent,
                        int allocationHistoryCount,
                        int allocationAgreementPercent,
                        int documentPolicyHistoryCount,
                        int documentPolicyAgreementPercent,
                        boolean documentNoteReliable) {

                boolean categoryIsHighlyReliable = historyCount >= 3 && categoryAgreementPercent >= 80;

                boolean allocationIsHighlyReliable = allocationHistoryCount == 0
                                || (allocationHistoryCount >= 3
                                                && allocationAgreementPercent >= 80);

                boolean documentPolicyIsHighlyReliable = type != FinancialTransactionType.EXPENSE
                                || (documentPolicyHistoryCount >= 3
                                                && documentPolicyAgreementPercent >= 80
                                                && documentNoteReliable);

                if (categoryIsHighlyReliable
                                && allocationIsHighlyReliable
                                && documentPolicyIsHighlyReliable) {

                        return ClassificationSuggestionConfidence.HIGH;
                }

                boolean documentPolicyIsReliableEnough = type != FinancialTransactionType.EXPENSE
                                || (documentPolicyHistoryCount >= 2
                                                && documentPolicyAgreementPercent >= 60
                                                && documentNoteReliable);

                if (historyCount >= 2
                                && categoryAgreementPercent >= 60
                                && documentPolicyIsReliableEnough) {

                        return ClassificationSuggestionConfidence.MEDIUM;
                }

                return ClassificationSuggestionConfidence.LOW;
        }

        private List<FinancialTransaction> findMatchingClassificationHistory(

                        UUID organizationId,

                        FinancialTransaction currentTransaction,

                        String normalizedRawDescription) {

                LocalDate settlementDate = currentTransaction.getSettlementDate();

                if (settlementDate == null) {
                        return List.of();
                }

                LocalDate historyStartDate = settlementDate.minusMonths(
                                CLASSIFICATION_HISTORY_LOOKBACK_MONTHS);

                List<FinancialTransaction> matches = new ArrayList<>();

                int page = 0;

                while (matches.size() < CLASSIFICATION_HISTORY_LIMIT) {

                        Slice<FinancialTransaction> candidateSlice = repository
                                        .findClassificationSuggestionCandidatePool(
                                                        organizationId,
                                                        currentTransaction.getId(),
                                                        currentTransaction.getType(),
                                                        historyStartDate,

                                                        PageRequest.of(page, CLASSIFICATION_HISTORY_PAGE_SIZE));

                        for (FinancialTransaction candidate : candidateSlice.getContent()) {

                                String candidateKey = normalizeSuggestionText(
                                                candidate.getRawDescription());

                                if (!normalizedRawDescription.equals(candidateKey)) {
                                        continue;
                                }

                                matches.add(candidate);

                                if (matches.size() == CLASSIFICATION_HISTORY_LIMIT) {
                                        break;
                                }
                        }

                        if (matches.size() == CLASSIFICATION_HISTORY_LIMIT
                                        || !candidateSlice.hasNext()) {
                                break;
                        }

                        page++;
                }

                return matches;
        }

        private FiscalDocumentPolicy findWinningFiscalDocumentPolicy(

                        List<FinancialTransaction> candidates) {

                if (candidates.isEmpty()) {
                        return null;
                }

                Map<FiscalDocumentPolicy, Long> counts = candidates.stream()

                                .map(
                                                FinancialTransaction::getFiscalDocumentPolicy)

                                .filter(
                                                Objects::nonNull)

                                .collect(
                                                Collectors.groupingBy(
                                                                Function.identity(),
                                                                Collectors.counting()));

                long highestCount = counts.values()
                                .stream()
                                .mapToLong(
                                                Long::longValue)
                                .max()
                                .orElse(0);

                return candidates.stream()

                                .map(
                                                FinancialTransaction::getFiscalDocumentPolicy)

                                .filter(
                                                Objects::nonNull)

                                .filter(
                                                policy -> counts.getOrDefault(
                                                                policy,
                                                                0L) == highestCount)

                                .findFirst()
                                .orElse(null);
        }

        private String resolveConsensusFiscalDocumentNote(
                        List<FinancialTransaction> candidates) {

                Map<String, Long> noteCounts = candidates.stream()

                                .map(
                                                FinancialTransaction::getFiscalDocumentNote)

                                .filter(
                                                note -> note != null
                                                                && !note.isBlank())

                                .map(
                                                String::trim)

                                .collect(
                                                Collectors.groupingBy(
                                                                note -> note.toLowerCase(
                                                                                Locale.ROOT),

                                                                Collectors.counting()));

                if (noteCounts.isEmpty()) {
                        return null;
                }

                long highestCount = noteCounts.values()
                                .stream()
                                .mapToLong(
                                                Long::longValue)
                                .max()
                                .orElse(0);

                int agreement = calculateAgreementPercent(
                                highestCount,
                                candidates.size());

                if (agreement < 60) {
                        return null;
                }

                return candidates.stream()

                                .map(
                                                FinancialTransaction::getFiscalDocumentNote)

                                .filter(
                                                note -> note != null
                                                                && !note.isBlank())

                                .map(
                                                String::trim)

                                .filter(
                                                note -> noteCounts.getOrDefault(
                                                                note.toLowerCase(
                                                                                Locale.ROOT),
                                                                0L) == highestCount)

                                .findFirst()
                                .orElse(null);
        }

        private void recalculateCreditCardStatementIfNeeded(
                        UUID organizationId,
                        FinancialTransaction financialTransaction) {

                if (financialTransaction.getCreditCardStatement() == null) {
                        return;
                }

                creditCardStatementCreditService
                                .recalculateCreditState(organizationId, financialTransaction.getCreditCardStatement());
        }

        private void validateCreditCardStatementAllowsChanges(
                        FinancialTransaction transaction) {

                CreditCardStatement statement = transaction.getCreditCardStatement();

                if (statement == null) {
                        return;
                }

                if (statement.getStatus() == CreditCardStatementStatus.PAID) {

                        throw new BusinessException(
                                        "Items from paid credit card statements cannot be changed");
                }

                if (statement.getStatus() == CreditCardStatementStatus.CANCELED) {

                        throw new BusinessException(
                                        "Items from canceled credit card statements cannot be changed");
                }
        }

        private void validateUserManagedTransaction(
                        FinancialTransaction financialTransaction) {

                if (financialTransaction.isTechnicalMovement()) {
                        throw new BusinessException("Technical movements are managed automatically");
                }
        }
}
