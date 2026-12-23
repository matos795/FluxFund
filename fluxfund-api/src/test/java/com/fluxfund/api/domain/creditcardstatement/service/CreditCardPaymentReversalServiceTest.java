package com.fluxfund.api.domain.creditcardstatement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementPayment;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementPaymentRepository;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementRepository;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionClassificationSnapshot;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionSource;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionClassificationSnapshotRepository;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.receipt.repository.ReceiptRepository;
import com.fluxfund.api.security.OrganizationAccessService;

@ExtendWith(MockitoExtension.class)
class CreditCardPaymentReversalServiceTest {

    @Mock private CreditCardStatementRepository statementRepository;
    @Mock private CreditCardStatementPaymentRepository paymentRepository;
    @Mock private FinancialTransactionRepository transactionRepository;
    @Mock private FinancialTransactionClassificationSnapshotRepository snapshotRepository;
    @Mock private AttachmentRepository attachmentRepository;
    @Mock private ReceiptRepository receiptRepository;
    @Mock private OrganizationAccessService organizationAccessService;
    @Mock private CreditCardStatementCreditService creditService;
    @Mock private AuditLogService auditLogService;

    @InjectMocks private CreditCardPaymentReversalService service;

    @Test
    void shouldUnlinkWrongBankTransactionAndRestoreItsOriginalState() {
        TestData data = data("100.00", "100.00", FinancialTransactionSource.OFX);
        FinancialTransactionClassificationSnapshot snapshot =
                FinancialTransactionClassificationSnapshot.capture(data.transaction());
        data.transaction().setType(FinancialTransactionType.TRANSFER);
        data.transaction().setTransferCounterpartyAccount(data.statement().getCreditCardAccount());
        data.payment().setPaymentTransaction(data.transaction());
        data.payment().setPaymentAccount(data.transaction().getAccount());
        stub(data);
        when(snapshotRepository.findByOrganizationIdAndFinancialTransactionId(
                data.organizationId(), data.transaction().getId())).thenReturn(Optional.of(snapshot));

        var response = service.reverse(
                data.organizationId(), data.statement().getId(), data.payment().getId(),
                CreditCardPaymentReversalType.UNLINK_BANK_TRANSACTION);

        assertThat(response.type()).isEqualTo(CreditCardPaymentReversalType.UNLINK_BANK_TRANSACTION);
        assertThat(data.payment().getPaymentTransaction()).isNull();
        assertThat(data.transaction().getType()).isEqualTo(FinancialTransactionType.EXPENSE);
        assertThat(data.transaction().getExternalId()).isEqualTo("BANK-1");
        verify(paymentRepository).save(data.payment());
        verify(snapshotRepository).delete(snapshot);
    }

    @Test
    void shouldUndoPartialPaymentAndReopenClosedOutstandingAmount() {
        TestData data = data("40.00", "100.00", FinancialTransactionSource.MANUAL);
        stub(data);
        when(paymentRepository.sumAmountByStatement(data.organizationId(), data.statement().getId()))
                .thenReturn(BigDecimal.ZERO);
        when(creditService.calculateStatementTotal(data.organizationId(), data.statement()))
                .thenReturn(new BigDecimal("100.00"));

        var response = service.reverse(
                data.organizationId(), data.statement().getId(), data.payment().getId(),
                CreditCardPaymentReversalType.UNDO_PAYMENT_REGISTRATION);

        assertThat(response.paidAmountAfter()).isEqualByComparingTo("0.00");
        assertThat(response.outstandingAmountAfter()).isEqualByComparingTo("100.00");
        assertThat(data.transaction().getStatus()).isEqualTo(FinancialTransactionStatus.CANCELED);
        verify(paymentRepository).delete(data.payment());
        verify(creditService).recalculateEntireChain(
                data.organizationId(), data.statement().getCreditCardAccount().getId());
    }

    @Test
    void shouldRemoveOverpaymentCreditAndRecalculateFutureChain() {
        TestData data = data("110.00", "100.00", FinancialTransactionSource.MANUAL);
        data.payment().setAppliedAmount(new BigDecimal("100.00"));
        data.payment().setAdvanceCreditAmount(new BigDecimal("10.00"));
        stub(data);
        when(paymentRepository.sumAmountByStatement(data.organizationId(), data.statement().getId()))
                .thenReturn(BigDecimal.ZERO);
        when(creditService.calculateStatementTotal(data.organizationId(), data.statement()))
                .thenReturn(new BigDecimal("100.00"));

        var response = service.reverse(
                data.organizationId(), data.statement().getId(), data.payment().getId(),
                CreditCardPaymentReversalType.UNDO_PAYMENT_REGISTRATION);

        assertThat(response.removedAdvanceCreditAmount()).isEqualByComparingTo("10.00");
        verify(creditService).recalculateEntireChain(
                data.organizationId(), data.statement().getCreditCardAccount().getId());
    }

    private void stub(TestData data) {
        when(statementRepository.findByIdAndOrganizationIdForUpdate(data.statement().getId(), data.organizationId()))
                .thenReturn(Optional.of(data.statement()));
        when(paymentRepository.findByIdAndOrganizationIdAndStatementIdForUpdate(
                data.payment().getId(), data.organizationId(), data.statement().getId()))
                .thenReturn(Optional.of(data.payment()));
        when(transactionRepository.findByIdAndOrganizationIdForUpdate(
                data.transaction().getId(), data.organizationId()))
                .thenReturn(Optional.of(data.transaction()));
        when(statementRepository.findAllByOrganizationIdAndCreditCardAccountIdAndStatusNotOrderByDueDateAsc(
                data.organizationId(), data.statement().getCreditCardAccount().getId(),
                CreditCardStatementStatus.CANCELED)).thenReturn(List.of(data.statement()));
    }

    private TestData data(String paymentAmount, String statementTotal, FinancialTransactionSource source) {
        UUID organizationId = UUID.randomUUID();
        Account card = new Account();
        card.setId(UUID.randomUUID());
        Account bank = new Account();
        bank.setId(UUID.randomUUID());
        CreditCardStatement statement = new CreditCardStatement();
        statement.setId(UUID.randomUUID());
        statement.setCreditCardAccount(card);
        statement.setDueDate(LocalDate.now().minusDays(10));
        statement.setStatus(CreditCardStatementStatus.PAID);
        FinancialTransaction transaction = new FinancialTransaction();
        transaction.setId(UUID.randomUUID());
        transaction.setAccount(bank);
        transaction.setSource(source);
        transaction.setStatus(FinancialTransactionStatus.SETTLED);
        transaction.setType(FinancialTransactionType.EXPENSE);
        transaction.setExpectedAmount(new BigDecimal(paymentAmount));
        transaction.setSettledAmount(new BigDecimal(paymentAmount));
        transaction.setInterestAmount(BigDecimal.ZERO);
        transaction.setDiscountAmount(BigDecimal.ZERO);
        transaction.setSettlementDate(LocalDate.now());
        transaction.setRawDescription("PAGAMENTO CARTAO");
        transaction.setExternalId("BANK-1");
        if (source == FinancialTransactionSource.MANUAL) {
            transaction.setType(FinancialTransactionType.TRANSFER);
            transaction.setTransferCounterpartyAccount(card);
        }
        CreditCardStatementPayment payment = new CreditCardStatementPayment();
        payment.setId(UUID.randomUUID());
        payment.setStatement(statement);
        payment.setPaymentTransaction(transaction);
        payment.setPaymentAccount(bank);
        payment.setPaymentDate(LocalDate.now());
        payment.setAmount(new BigDecimal(paymentAmount));
        payment.setAppliedAmount(new BigDecimal(paymentAmount).min(new BigDecimal(statementTotal)));
        payment.setAdvanceCreditAmount(new BigDecimal(paymentAmount).subtract(payment.getAppliedAmount()));
        return new TestData(organizationId, statement, transaction, payment);
    }

    private record TestData(
            UUID organizationId,
            CreditCardStatement statement,
            FinancialTransaction transaction,
            CreditCardStatementPayment payment) {
    }
}
