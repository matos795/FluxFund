package com.fluxfund.api.domain.creditcardstatement.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fluxfund.api.domain.attachment.repository.AttachmentRepository;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementPayment;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.dto.CreditCardPaymentReversalCheckResponse;
import com.fluxfund.api.domain.creditcardstatement.dto.CreditCardPaymentReversalResponse;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementPaymentRepository;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementRepository;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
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
public class CreditCardPaymentReversalService {

    private final CreditCardStatementRepository statementRepository;
    private final CreditCardStatementPaymentRepository paymentRepository;
    private final FinancialTransactionRepository transactionRepository;
    private final FinancialTransactionClassificationSnapshotRepository snapshotRepository;
    private final AttachmentRepository attachmentRepository;
    private final ReceiptRepository receiptRepository;
    private final OrganizationAccessService organizationAccessService;
    private final CreditCardStatementCreditService creditService;
    private final AuditLogService auditLogService;

    public CreditCardPaymentReversalCheckResponse check(
            UUID organizationId,
            UUID statementId,
            UUID paymentId,
            CreditCardPaymentReversalType type) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        CreditCardStatement statement = statementRepository
                .findByIdAndOrganizationId(statementId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card statement not found"));
        CreditCardStatementPayment payment = paymentRepository
                .findByIdAndOrganizationIdAndStatementId(paymentId, organizationId, statementId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card statement payment not found"));
        return buildCheck(organizationId, statement, payment, type);
    }

    @Transactional
    public CreditCardPaymentReversalResponse reverse(
            UUID organizationId,
            UUID statementId,
            UUID paymentId,
            CreditCardPaymentReversalType type) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        CreditCardStatement statement = statementRepository
                .findByIdAndOrganizationIdForUpdate(statementId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card statement not found"));
        CreditCardStatementPayment payment = paymentRepository
                .findByIdAndOrganizationIdAndStatementIdForUpdate(paymentId, organizationId, statementId)
                .orElseThrow(() -> new ResourceNotFoundException("Credit card statement payment not found"));
        if (payment.getPaymentTransaction() != null) {
            FinancialTransaction lockedTransaction = transactionRepository
                    .findByIdAndOrganizationIdForUpdate(
                            payment.getPaymentTransaction().getId(), organizationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Payment transaction not found"));
            payment.setPaymentTransaction(lockedTransaction);
        }
        CreditCardPaymentReversalCheckResponse check = buildCheck(organizationId, statement, payment, type);
        if (!check.canReverse()) {
            throw new BusinessException("Credit card payment reversal is blocked: " + check.blockers());
        }

        UUID paymentTransactionId = payment.getPaymentTransaction() == null
                ? null : payment.getPaymentTransaction().getId();
        BigDecimal removedAdvanceCredit = BigDecimal.ZERO;

        switch (type) {
            case UNLINK_BANK_TRANSACTION -> unlinkBankTransaction(organizationId, payment);
            case UNDO_PAYMENT_REGISTRATION -> {
                removedAdvanceCredit = Objects.requireNonNullElse(
                        payment.getAdvanceCreditAmount(), BigDecimal.ZERO);
                undoPaymentRegistration(organizationId, payment);
            }
            case UNMARK_OPENING_BALANCE -> {
                payment.setOpeningBalance(false);
                paymentRepository.save(payment);
            }
        }

        creditService.recalculateEntireChain(
                organizationId, statement.getCreditCardAccount().getId());
        refreshStatementLifecycleChain(organizationId, statement.getCreditCardAccount().getId());

        BigDecimal paidAfter = Objects.requireNonNullElse(
                paymentRepository.sumAmountByStatement(organizationId, statementId), BigDecimal.ZERO);
        BigDecimal totalAfter = Objects.requireNonNullElse(
                creditService.calculateStatementTotal(organizationId, statement), BigDecimal.ZERO);
        BigDecimal outstandingAfter = totalAfter.subtract(paidAfter).max(BigDecimal.ZERO);

        AuditAction auditAction = switch (type) {
            case UNLINK_BANK_TRANSACTION -> AuditAction.UNLINK_CREDIT_CARD_PAYMENT;
            case UNDO_PAYMENT_REGISTRATION -> AuditAction.UNDO_CREDIT_CARD_PAYMENT;
            case UNMARK_OPENING_BALANCE -> AuditAction.UNMARK_CREDIT_CARD_OPENING_BALANCE;
        };
        auditLogService.record(
                organizationId,
                AuditEntityType.CREDIT_CARD_STATEMENT,
                statementId,
                auditAction,
                "Credit card payment reversal: type=%s, payment=%s, transaction=%s"
                        .formatted(type, paymentId, paymentTransactionId));

        return new CreditCardPaymentReversalResponse(
                statementId, paymentId, paymentTransactionId, type,
                paidAfter, outstandingAfter, removedAdvanceCredit, statement.getStatus());
    }

    private void unlinkBankTransaction(UUID organizationId, CreditCardStatementPayment payment) {
        FinancialTransaction transaction = payment.getPaymentTransaction();
        var snapshot = snapshotRepository
                .findByOrganizationIdAndFinancialTransactionId(organizationId, transaction.getId())
                .orElseThrow(() -> new BusinessException("Original bank transaction state is unavailable"));
        snapshot.restore(transaction);
        transactionRepository.save(transaction);
        snapshotRepository.delete(snapshot);
        payment.setPaymentTransaction(null);
        payment.setPaymentAccount(null);
        paymentRepository.save(payment);
    }

    private void undoPaymentRegistration(UUID organizationId, CreditCardStatementPayment payment) {
        FinancialTransaction transaction = payment.getPaymentTransaction();
        if (transaction != null) {
            if (transaction.getSource() == FinancialTransactionSource.MANUAL) {
                transaction.setStatus(FinancialTransactionStatus.CANCELED);
                transactionRepository.save(transaction);
            } else {
                var snapshot = snapshotRepository
                        .findByOrganizationIdAndFinancialTransactionId(organizationId, transaction.getId())
                        .orElseThrow(() -> new BusinessException("Original bank transaction state is unavailable"));
                snapshot.restore(transaction);
                transactionRepository.save(transaction);
                snapshotRepository.delete(snapshot);
            }
        }
        paymentRepository.delete(payment);
        paymentRepository.flush();
    }

    private CreditCardPaymentReversalCheckResponse buildCheck(
            UUID organizationId,
            CreditCardStatement statement,
            CreditCardStatementPayment payment,
            CreditCardPaymentReversalType type) {
        FinancialTransaction transaction = payment.getPaymentTransaction();
        long attachmentCount = transaction == null ? 0
                : attachmentRepository.countByOrganizationIdAndFinancialTransactionId(
                        organizationId, transaction.getId());
        long receiptCount = transaction == null ? 0
                : receiptRepository.countByOrganizationIdAndFinancialTransactionId(
                        organizationId, transaction.getId());
        List<CreditCardPaymentReversalBlocker> blockers = new ArrayList<>();

        if (type == CreditCardPaymentReversalType.UNLINK_BANK_TRANSACTION) {
            if (transaction == null) blockers.add(CreditCardPaymentReversalBlocker.PAYMENT_NOT_LINKED);
            if (transaction != null && transaction.getSource() == FinancialTransactionSource.MANUAL) {
                blockers.add(CreditCardPaymentReversalBlocker.MANUAL_TRANSACTION_REQUIRES_PAYMENT_UNDO);
            }
        }
        if (type == CreditCardPaymentReversalType.UNDO_PAYMENT_REGISTRATION
                && payment.getStatementExternalId() != null) {
            blockers.add(CreditCardPaymentReversalBlocker.IMPORTED_STATEMENT_PAYMENT);
        }
        if (type == CreditCardPaymentReversalType.UNMARK_OPENING_BALANCE
                && !payment.isOpeningBalance()) {
            blockers.add(CreditCardPaymentReversalBlocker.PAYMENT_NOT_OPENING_BALANCE);
        }
        boolean changesTransaction = type == CreditCardPaymentReversalType.UNLINK_BANK_TRANSACTION
                || type == CreditCardPaymentReversalType.UNDO_PAYMENT_REGISTRATION;
        if (changesTransaction
                && transaction != null
                && transaction.getSource() != FinancialTransactionSource.MANUAL) {
            boolean snapshotAvailable = snapshotRepository
                    .findByOrganizationIdAndFinancialTransactionId(organizationId, transaction.getId())
                    .isPresent();
            if (!snapshotAvailable) {
                blockers.add(CreditCardPaymentReversalBlocker.ORIGINAL_TRANSACTION_STATE_UNAVAILABLE);
            }
        }
        if (changesTransaction && transaction != null && !hasExpectedPaymentShape(statement, transaction)) {
            blockers.add(CreditCardPaymentReversalBlocker.TRANSACTION_CHANGED);
        }
        if (changesTransaction && transaction != null && paymentRepository
                .countByOrganizationIdAndPaymentTransactionId(organizationId, transaction.getId()) > 1) {
            blockers.add(CreditCardPaymentReversalBlocker.SHARED_PAYMENT_TRANSACTION);
        }
        if (changesTransaction && attachmentCount > 0) {
            blockers.add(CreditCardPaymentReversalBlocker.ATTACHMENTS);
        }
        if (changesTransaction && receiptCount > 0) {
            blockers.add(CreditCardPaymentReversalBlocker.RECEIPTS);
        }

        BigDecimal currentPaid = Objects.requireNonNullElse(
                paymentRepository.sumAmountByStatement(organizationId, statement.getId()), BigDecimal.ZERO);
        BigDecimal projectedPaid = type == CreditCardPaymentReversalType.UNDO_PAYMENT_REGISTRATION
                ? currentPaid.subtract(payment.getAmount()).max(BigDecimal.ZERO)
                : currentPaid;
        BigDecimal total = Objects.requireNonNullElse(
                creditService.calculateStatementTotal(organizationId, statement), BigDecimal.ZERO);
        BigDecimal projectedOutstanding = total.subtract(projectedPaid).max(BigDecimal.ZERO);

        List<String> willReverse = switch (type) {
            case UNLINK_BANK_TRANSACTION -> List.of(
                    "vínculo entre pagamento e saída bancária",
                    "classificação de transferência aplicada à saída");
            case UNDO_PAYMENT_REGISTRATION -> {
                List<String> changes = new ArrayList<>(List.of(
                        "registro do pagamento na fatura",
                        "crédito antecipado e cadeia futura derivados"));
                if (transaction != null && transaction.getSource() == FinancialTransactionSource.MANUAL) {
                    changes.add("transferência manual de pagamento, que será cancelada");
                } else if (transaction != null) {
                    changes.add("classificação de transferência aplicada à saída importada");
                }
                yield List.copyOf(changes);
            }
            case UNMARK_OPENING_BALANCE -> List.of("marcação de pagamento anterior ao início");
        };
        List<String> willPreserve = List.of(
                "fatura e seus itens",
                "transação bancária importada, quando existente",
                "descrição bruta, identificador externo, conta, datas e valores originais");
        String expectedResult = switch (type) {
            case UNLINK_BANK_TRANSACTION -> "O pagamento continuará aguardando conciliação com a saída correta.";
            case UNDO_PAYMENT_REGISTRATION -> "Os totais, o status e os créditos desta e das faturas futuras serão recalculados.";
            case UNMARK_OPENING_BALANCE -> "O pagamento voltará a exigir conciliação bancária.";
        };

        return new CreditCardPaymentReversalCheckResponse(
                statement.getId(), payment.getId(), transaction == null ? null : transaction.getId(), type,
                payment.getAmount(), payment.getAppliedAmount(), payment.getAdvanceCreditAmount(),
                projectedPaid, projectedOutstanding, attachmentCount, receiptCount,
                blockers.isEmpty(), List.copyOf(blockers), willReverse, willPreserve, expectedResult);
    }

    private boolean hasExpectedPaymentShape(CreditCardStatement statement, FinancialTransaction transaction) {
        return transaction.getType() == FinancialTransactionType.TRANSFER
                && transaction.getTransferCounterpartyAccount() != null
                && transaction.getTransferCounterpartyAccount().getId()
                        .equals(statement.getCreditCardAccount().getId());
    }

    private void refreshStatementLifecycleChain(UUID organizationId, UUID creditCardAccountId) {
        List<CreditCardStatement> statements = statementRepository
                .findAllByOrganizationIdAndCreditCardAccountIdAndStatusNotOrderByDueDateAsc(
                        organizationId, creditCardAccountId, CreditCardStatementStatus.CANCELED);
        for (CreditCardStatement statement : statements) {
            BigDecimal total = Objects.requireNonNullElse(
                    creditService.calculateStatementTotal(organizationId, statement), BigDecimal.ZERO);
            BigDecimal paid = Objects.requireNonNullElse(
                    paymentRepository.sumAmountByStatement(organizationId, statement.getId()), BigDecimal.ZERO);
            long unlinked = paymentRepository
                    .countByOrganizationIdAndStatementIdAndPaymentTransactionIsNullAndOpeningBalanceFalse(
                            organizationId, statement.getId());
            boolean cycleEnded = cycleEnded(statement);
            boolean fullyPaid = total.compareTo(BigDecimal.ZERO) > 0 && paid.compareTo(total) >= 0;

            if (fullyPaid && unlinked == 0 && cycleEnded) {
                statement.setStatus(CreditCardStatementStatus.PAID);
                paymentRepository
                        .findFirstByOrganizationIdAndStatementIdOrderByPaymentDateDescCreatedAtDesc(
                                organizationId, statement.getId())
                        .ifPresent(latest -> {
                            statement.setPaymentDate(latest.getPaymentDate());
                            statement.setPaymentAccount(latest.getPaymentAccount());
                            statement.setPaymentTransaction(latest.getPaymentTransaction());
                        });
            } else {
                statement.setStatus(cycleEnded
                        ? CreditCardStatementStatus.CLOSED
                        : CreditCardStatementStatus.OPEN);
                statement.setPaymentDate(null);
                statement.setPaymentAccount(null);
                statement.setPaymentTransaction(null);
            }
            statementRepository.save(statement);
        }
    }

    private boolean cycleEnded(CreditCardStatement statement) {
        LocalDate end = statement.getClosingDate() != null
                ? statement.getClosingDate()
                : statement.getDueDate();
        return end != null && end.isBefore(LocalDate.now());
    }
}
