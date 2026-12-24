package com.fluxfund.api.domain.creditcardstatement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.ArgumentCaptor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatement;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementPayment;
import com.fluxfund.api.domain.creditcardstatement.CreditCardStatementStatus;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementPaymentRepository;
import com.fluxfund.api.domain.creditcardstatement.repository.CreditCardStatementRepository;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionStatus;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.ofx.OfxTextNormalizer;
import com.fluxfund.api.shared.importer.FileImportPreview;

@ExtendWith(MockitoExtension.class)
class CreditCardStatementOfxImportServiceTest {

    @Mock
    private CreditCardStatementRepository statementRepository;

    @Mock
    private FinancialTransactionRepository financialTransactionRepository;

    @Mock
    private OrganizationAccessService organizationAccessService;

    @Mock
    private OfxTextNormalizer ofxTextNormalizer;

    @Mock
    private CreditCardStatementPaymentRepository paymentRepository;

    @Mock
    private CreditCardOfxEntryClassifier entryClassifier;

    @Mock
    private CreditCardStatementCreditService creditService;

    @InjectMocks
    private CreditCardStatementOfxImportService service;

    @Test
    void shouldImportPositiveOpeningBalanceAsPreviousCredit()
            throws Exception {

        // GIVEN
        UUID organizationId = UUID.randomUUID();

        UUID statementId = UUID.randomUUID();

        Organization organization = new Organization();

        organization.setId(
                organizationId);

        Account creditCardAccount = new Account();

        creditCardAccount.setId(
                UUID.randomUUID());

        creditCardAccount.setOrganization(
                organization);

        CreditCardStatement statement = new CreditCardStatement();

        statement.setId(
                statementId);

        statement.setOrganization(
                organization);

        statement.setCreditCardAccount(
                creditCardAccount);

        statement.setStatus(
                CreditCardStatementStatus.OPEN);

        statement.setPreviousBalanceAmount(
                BigDecimal.ZERO);

        statement.setPreviousCreditAmount(
                BigDecimal.ZERO);

        when(statementRepository
                .findByIdAndOrganizationId(
                        statementId,
                        organizationId))
                .thenReturn(
                        Optional.of(statement));
        when(statementRepository.findByIdAndOrganizationIdForUpdate(statementId, organizationId))
                .thenReturn(Optional.of(statement));

        when(statementRepository
                .save(any(CreditCardStatement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(ofxTextNormalizer
                .normalize(anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(entryClassifier
                .classify(
                        any(),
                        anyString()))
                .thenReturn(
                        CreditCardOfxEntryType.EXPENSE);

        when(financialTransactionRepository
                .findByOrganizationIdAndCreditCardStatementIdAndExternalId(
                        organizationId,
                        statementId,
                        "TEST-EXPENSE-1"))
                .thenReturn(
                        Optional.empty());

        when(financialTransactionRepository
                .save(any(FinancialTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        InputStream inputStream = getClass()
                .getResourceAsStream(
                        "/ofx/credit-card-positive-opening-balance.ofx");

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "credit-card-positive-opening-balance.ofx",
                "application/x-ofx",
                inputStream);

        var preview = service.preview(organizationId, statementId, file);
        assertThat(preview.items()).extracting(FileImportPreview.Item::status)
                .containsExactly(FileImportPreview.Status.READY);
        assertThat(preview.openingBalance().previousCredit()).isEqualByComparingTo("44.11");
        assertThat(statement.getPreviousCreditAmount()).isEqualByComparingTo("0.00");
        verifyNoInteractions(creditService);

        service.importOfx(
                organizationId,
                statementId,
                file, new FileImportPreview.Selection(preview.version(), List.of(0)));

        // THEN
        assertThat(
                statement.getPreviousBalanceAmount())
                .isEqualByComparingTo(
                        "0.00");

        assertThat(
                statement.getPreviousCreditAmount())
                .isEqualByComparingTo(
                        "44.11");
    }

    @Test
    void previewsPreviousPaymentAndReviewAndConfirmsOnlySelectedReconciliation() throws Exception {
        UUID organizationId = UUID.randomUUID();
        UUID statementId = UUID.randomUUID();
        CreditCardStatement statement = new CreditCardStatement();
        statement.setId(statementId);
        statement.setStatus(CreditCardStatementStatus.OPEN);
        when(statementRepository.findByIdAndOrganizationId(statementId, organizationId)).thenReturn(Optional.of(statement));
        when(statementRepository.findByIdAndOrganizationIdForUpdate(statementId, organizationId))
                .thenReturn(Optional.of(statement));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        var classifier = new CreditCardOfxEntryClassifier();
        when(entryClassifier.classify(any(), anyString())).thenAnswer(invocation ->
                classifier.classify(invocation.getArgument(0), invocation.getArgument(1)));

        var canceled = new FinancialTransaction();
        canceled.setId(UUID.randomUUID());
        canceled.setStatus(FinancialTransactionStatus.CANCELED);
        when(financialTransactionRepository.findByOrganizationIdAndCreditCardStatementIdAndExternalId(
                organizationId, statementId, "TEST-EXPENSE-1")).thenReturn(Optional.of(canceled));
        var existingPayment = new CreditCardStatementPayment();
        existingPayment.setId(UUID.randomUUID());
        existingPayment.setAmount(new BigDecimal("30.00"));
        when(paymentRepository.findPossibleStatementMatches(
                any(), any(), any(), any(), any())).thenReturn(List.of(existingPayment));

        String contents;
        try (InputStream input = getClass().getResourceAsStream("/ofx/credit-card-positive-opening-balance.ofx")) {
            contents = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        contents = contents.replace("</BANKTRANLIST>",
                ofxRow("PAYMENT", "20260806120000", "25.00", "PREVIOUS", "Pagamento anterior")
                        + ofxRow("PAYMENT", "20260807120000", "30.00", "CURRENT", "Pagamento atual")
                        + ofxRow("CREDIT", "20260808120000", "10.00", "REVIEW", "Credito")
                        + "</BANKTRANLIST>").replace("<BALAMT>-55.89", "<BALAMT>-60.00");
        var file = new MockMultipartFile("file", "fatura.ofx", "application/x-ofx",
                contents.getBytes(StandardCharsets.UTF_8));

        var preview = service.preview(organizationId, statementId, file);
        assertThat(preview.items()).extracting(FileImportPreview.Item::status).containsExactly(
                FileImportPreview.Status.RESTORE, FileImportPreview.Status.PREVIOUS_PAYMENT,
                FileImportPreview.Status.RECONCILE, FileImportPreview.Status.REVIEW);
        assertThat(existingPayment.getStatementExternalId()).isNull();

        var response = service.importOfx(organizationId, statementId, file,
                new FileImportPreview.Selection(preview.version(), List.of(2)));

        assertThat(response.reconciledPaymentCount()).isEqualTo(1);
        assertThat(response.detectedPaymentCount()).isZero();
        var payment = ArgumentCaptor.forClass(CreditCardStatementPayment.class);
        verify(paymentRepository).save(payment.capture());
        assertThat(payment.getValue()).isSameAs(existingPayment);
        assertThat(existingPayment.getStatementExternalId()).isEqualTo("CURRENT");
        verify(financialTransactionRepository, never()).save(any());
        assertThat(canceled.getStatus()).isEqualTo(FinancialTransactionStatus.CANCELED);
    }

    private String ofxRow(String type, String date, String value, String fitid, String memo) {
        return """
                <STMTTRN>
                <TRNTYPE>%s
                <DTPOSTED>%s
                <TRNAMT>%s
                <FITID>%s
                <MEMO>%s
                </STMTTRN>
                """.formatted(type, date, value, fitid, memo);
    }
}
