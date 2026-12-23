package com.fluxfund.api.domain.financialtransaction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.account.repository.AccountRepository;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.FinancialTransactionType;
import com.fluxfund.api.domain.financialtransaction.TechnicalMovementType;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportConfirmRequest;
import com.fluxfund.api.domain.financialtransaction.dto.OfxImportPreviewStatus;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.importbatch.ImportBatch;
import com.fluxfund.api.domain.importbatch.repository.ImportBatchRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.domain.organization.repository.OrganizationRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.ofx.OfxTextNormalizer;

@ExtendWith(MockitoExtension.class)
class OfxImportServiceTest {

    @Mock
    private FinancialTransactionRepository financialTransactionRepository;

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private OrganizationAccessService organizationAccessService;

    @Mock
    private AuditLogService auditLogService;

    @Mock
    private OfxTextNormalizer ofxTextNormalizer;

    @Mock
    private ImportBatchRepository importBatchRepository;

    @Mock
    private NubankPixCreditBridgeDetector technicalMovementDetector;

    @InjectMocks
    private OfxImportService service;

    @Test
    void shouldPersistDetectedOfxEntriesAsTechnicalMovements() {

        UUID organizationId = UUID.randomUUID();

        UUID accountId = UUID.randomUUID();

        Organization organization = new Organization();

        Account account = new Account();

        when(organizationRepository
                .findByIdAndActiveTrue(organizationId))
                .thenReturn(Optional.of(organization));

        when(accountRepository
                .findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(account));

        when(importBatchRepository
                .save(any(ImportBatch.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(ofxTextNormalizer
                .normalize(anyString()))
                .thenAnswer(invocation -> invocation.getArgument(0));

        when(technicalMovementDetector
                .detect(anyList()))
                .thenReturn(Map.of(
                        "pix-credit-123",
                        TechnicalMovementType.NUBANK_PIX_CREDIT_BRIDGE,
                        "pix-credit-123:reversal",
                        TechnicalMovementType.NUBANK_PIX_CREDIT_BRIDGE));

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "nubank.ofx",
                "application/x-ofx",
                minimalOfx().getBytes(StandardCharsets.UTF_8));

        var response = service.importOfx(organizationId, accountId, file);

        ArgumentCaptor<FinancialTransaction> captor = ArgumentCaptor.forClass(FinancialTransaction.class);

        verify(financialTransactionRepository, times(2))
                .save(captor.capture());

        List<FinancialTransaction> savedTransactions = captor.getAllValues();

        assertThat(response.imported()).isEqualTo(2);

        assertThat(savedTransactions)
                .allSatisfy(transaction -> {

                    assertThat(
                            transaction.isTechnicalMovement())
                            .isTrue();

                    assertThat(
                            transaction.getTechnicalMovementType())
                            .isEqualTo(TechnicalMovementType.NUBANK_PIX_CREDIT_BRIDGE);
                });
    }

    @Test
    void shouldPreviewOverlappingExportWithSameFitidAndDifferentFitidFingerprintWithoutSilentlyDiscarding() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(new Account()));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));

        FinancialTransaction exact = existing("pix-credit-123", FinancialTransactionType.INCOME,
                "Valor adicionado para Pix no Credito", "50.00");
        when(financialTransactionRepository.findAllByOrganizationIdAndAccountIdAndExternalId(
                organizationId, accountId, "pix-credit-123")).thenReturn(List.of(exact));

        FinancialTransaction possible = existing("old-fitid", FinancialTransactionType.EXPENSE,
                "Transferencia enviada pelo Pix", "50.00");
        when(financialTransactionRepository.findFingerprintCandidates(
                eq(organizationId), eq(accountId), eq(LocalDate.of(2026, 8, 18)),
                eq(FinancialTransactionType.EXPENSE), any(BigDecimal.class)))
                .thenReturn(List.of(possible));

        var preview = service.preview(organizationId, accountId,
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), ofxFile());

        assertThat(preview.items()).hasSize(2);
        assertThat(preview.items().get(0).status()).isEqualTo(OfxImportPreviewStatus.EXACT_DUPLICATE);
        assertThat(preview.items().get(1).status()).isEqualTo(OfxImportPreviewStatus.POSSIBLE_DUPLICATE);
        assertThat(preview.items().get(1).selectedByDefault()).isFalse();
        assertThat(preview.items().get(1).existingTransaction().externalId()).isEqualTo("old-fitid");
    }

    @Test
    void shouldKeepDifferentDescriptionAndExcludeOutsideSelectedPeriodByDefault() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(new Account()));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        FinancialTransaction sameValueDifferentDescription = existing(
                "another-fitid", FinancialTransactionType.EXPENSE, "DESCRICAO DIFERENTE", "50.00");
        when(financialTransactionRepository.findFingerprintCandidates(
                eq(organizationId), eq(accountId), eq(LocalDate.of(2026, 8, 18)),
                any(FinancialTransactionType.class), any(BigDecimal.class)))
                .thenAnswer(invocation -> invocation.getArgument(3) == FinancialTransactionType.EXPENSE
                        ? List.of(sameValueDifferentDescription)
                        : List.of());

        var preview = service.preview(organizationId, accountId,
                LocalDate.of(2026, 8, 19), LocalDate.of(2026, 8, 31), ofxFile());

        assertThat(preview.items()).allSatisfy(item -> {
            assertThat(item.outsideSelectedPeriod()).isTrue();
            assertThat(item.selectedByDefault()).isFalse();
        });
        assertThat(preview.items().get(1).status()).isEqualTo(OfxImportPreviewStatus.NEW);
    }

    @Test
    void shouldTreatSameDescriptionOnDifferentDateAsNew() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(new Account()));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(financialTransactionRepository.findFingerprintCandidates(
                eq(organizationId), eq(accountId), eq(LocalDate.of(2026, 8, 18)),
                any(FinancialTransactionType.class), any(BigDecimal.class)))
                .thenReturn(List.of());

        var preview = service.preview(organizationId, accountId,
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31), ofxFile());

        assertThat(preview.items()).allSatisfy(item ->
                assertThat(item.status()).isEqualTo(OfxImportPreviewStatus.NEW));
    }

    @Test
    void shouldImportPossibleDuplicateOnlyAfterExplicitConfirmation() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Organization organization = new Organization();
        Account account = new Account();
        when(organizationRepository.findByIdAndActiveTrue(organizationId)).thenReturn(Optional.of(organization));
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(account));
        when(importBatchRepository.save(any(ImportBatch.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(technicalMovementDetector.detect(anyList())).thenReturn(Map.of());

        FinancialTransaction possible = existing("old-fitid", FinancialTransactionType.EXPENSE,
                "Transferencia enviada pelo Pix", "50.00");
        when(financialTransactionRepository.findFingerprintCandidates(
                eq(organizationId), eq(accountId), eq(LocalDate.of(2026, 8, 18)),
                eq(FinancialTransactionType.EXPENSE), any(BigDecimal.class)))
                .thenReturn(List.of(possible));

        OfxImportConfirmRequest request = new OfxImportConfirmRequest(
                LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 31),
                List.of("pix-credit-123:reversal"),
                List.of("pix-credit-123:reversal"),
                List.of(),
                List.of());

        var response = service.confirmImport(organizationId, accountId, request, ofxFile());

        assertThat(response.imported()).isEqualTo(1);
        assertThat(response.failed()).isZero();
        verify(financialTransactionRepository).save(any(FinancialTransaction.class));
    }

    @Test
    void shouldClassifySameFitidAndSameEconomicIdentityAsExactDuplicate() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        preparePreview(organizationId, accountId);
        FinancialTransaction existing = existing("N1015F", FinancialTransactionType.EXPENSE,
                "PAGAMENTO FORNECEDOR", "125.40", LocalDate.of(2026, 12, 10), "DOC-10");
        when(financialTransactionRepository.findAllByOrganizationIdAndAccountIdAndExternalId(
                organizationId, accountId, "N1015F")).thenReturn(List.of(existing));

        var item = service.preview(organizationId, accountId,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                ofxFile("N1015F", "20261210120000", "-125.40", "Pagamento fornecedor", "DOC-10"))
                .items().get(0);

        assertThat(item.status()).isEqualTo(OfxImportPreviewStatus.EXACT_DUPLICATE);
        assertThat(item.selectedByDefault()).isFalse();
    }

    @Test
    void shouldClassifySameFitidWithDifferentDateAsExternalIdCollision() {
        assertCollision(
                existing("N1015F", FinancialTransactionType.EXPENSE, "PAGAMENTO FORNECEDOR", "125.40",
                        LocalDate.of(2026, 11, 10), "DOC-10"),
                ofxFile("N1015F", "20261210120000", "-125.40", "Pagamento fornecedor", "DOC-10"));
    }

    @Test
    void shouldClassifySameFitidWithDifferentAmountAsExternalIdCollision() {
        assertCollision(
                existing("N1015F", FinancialTransactionType.EXPENSE, "PAGAMENTO FORNECEDOR", "99.90",
                        LocalDate.of(2026, 12, 10), "DOC-10"),
                ofxFile("N1015F", "20261210120000", "-125.40", "Pagamento fornecedor", "DOC-10"));
    }

    @Test
    void shouldClassifySameFitidWithMateriallyDifferentDescriptionAsExternalIdCollision() {
        assertCollision(
                existing("N1015F", FinancialTransactionType.EXPENSE, "OUTRA OPERACAO", "125.40",
                        LocalDate.of(2026, 12, 10), "DOC-10"),
                ofxFile("N1015F", "20261210120000", "-125.40", "Pagamento fornecedor", "DOC-10"));
    }

    @Test
    void shouldKeepDifferentFitidWithSameFingerprintAsPossibleDuplicate() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        preparePreview(organizationId, accountId);
        FinancialTransaction existing = existing("OLD-FITID", FinancialTransactionType.EXPENSE,
                "PAGAMENTO FORNECEDOR", "125.40", LocalDate.of(2026, 12, 10), "DOC-10");
        when(financialTransactionRepository.findFingerprintCandidates(
                eq(organizationId), eq(accountId), eq(LocalDate.of(2026, 12, 10)),
                eq(FinancialTransactionType.EXPENSE), any(BigDecimal.class))).thenReturn(List.of(existing));

        var item = service.preview(organizationId, accountId,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                ofxFile("NEW-FITID", "20261210120000", "-125.40", "Pagamento fornecedor", "DOC-10"))
                .items().get(0);

        assertThat(item.status()).isEqualTo(OfxImportPreviewStatus.POSSIBLE_DUPLICATE);
        assertThat(item.selectedByDefault()).isFalse();
    }

    @Test
    void shouldImportHistoricalN1015fCollisionAfterExplicitConfirmationWithoutIgnoringIt() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Organization organization = new Organization();
        Account account = new Account();
        when(organizationRepository.findByIdAndActiveTrue(organizationId)).thenReturn(Optional.of(organization));
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(account));
        when(importBatchRepository.save(any(ImportBatch.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(technicalMovementDetector.detect(anyList())).thenReturn(Map.of());
        FinancialTransaction oldN1015f = existing("N1015F", FinancialTransactionType.INCOME,
                "TRANSFERENCIA ANTIGA", "10.00", LocalDate.of(2026, 2, 3), "OLD-DOC");
        when(financialTransactionRepository.findAllByOrganizationIdAndAccountIdAndExternalId(
                organizationId, accountId, "N1015F")).thenReturn(List.of(oldN1015f));

        OfxImportConfirmRequest request = new OfxImportConfirmRequest(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                List.of("N1015F"), List.of(), List.of("N1015F"), List.of());
        var response = service.confirmImport(organizationId, accountId, request,
                ofxFile("N1015F", "20261210120000", "-125.40", "Pagamento dezembro", "DEC-DOC"));

        assertThat(response.imported()).isEqualTo(1);
        assertThat(response.ignoredDuplicates()).isZero();
        assertThat(response.failed()).isZero();
        ArgumentCaptor<FinancialTransaction> saved = ArgumentCaptor.forClass(FinancialTransaction.class);
        verify(financialTransactionRepository).save(saved.capture());
        assertThat(saved.getValue().getExternalId()).isEqualTo("N1015F");
        assertThat(saved.getValue().getImportIdentityKey()).hasSize(64);
    }

    @Test
    void shouldStillIgnoreAnExactlyRepeatedFile() {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Organization organization = new Organization();
        Account account = new Account();
        when(organizationRepository.findByIdAndActiveTrue(organizationId)).thenReturn(Optional.of(organization));
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(account));
        when(importBatchRepository.save(any(ImportBatch.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
        when(technicalMovementDetector.detect(anyList())).thenReturn(Map.of());
        FinancialTransaction existing = existing("N1015F", FinancialTransactionType.EXPENSE,
                "PAGAMENTO FORNECEDOR", "125.40", LocalDate.of(2026, 12, 10), "DOC-10");
        when(financialTransactionRepository.findAllByOrganizationIdAndAccountIdAndExternalId(
                organizationId, accountId, "N1015F")).thenReturn(List.of(existing));

        OfxImportConfirmRequest request = new OfxImportConfirmRequest(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31),
                List.of("N1015F"), List.of(), List.of(), List.of());
        var response = service.confirmImport(organizationId, accountId, request,
                ofxFile("N1015F", "20261210120000", "-125.40", "Pagamento fornecedor", "DOC-10"));

        assertThat(response.imported()).isZero();
        assertThat(response.ignoredDuplicates()).isEqualTo(1);
        assertThat(response.failed()).isZero();
    }

    private void assertCollision(FinancialTransaction existing, MockMultipartFile file) {
        UUID organizationId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        preparePreview(organizationId, accountId);
        when(financialTransactionRepository.findAllByOrganizationIdAndAccountIdAndExternalId(
                organizationId, accountId, "N1015F")).thenReturn(List.of(existing));

        var item = service.preview(organizationId, accountId,
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), file).items().get(0);

        assertThat(item.status()).isEqualTo(OfxImportPreviewStatus.EXTERNAL_ID_COLLISION);
        assertThat(item.selectedByDefault()).isFalse();
        assertThat(item.externalId()).isEqualTo("N1015F");
        assertThat(item.existingTransaction()).isNotNull();
    }

    private void preparePreview(UUID organizationId, UUID accountId) {
        when(accountRepository.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId))
                .thenReturn(Optional.of(new Account()));
        when(ofxTextNormalizer.normalize(anyString())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private FinancialTransaction existing(
            String externalId, FinancialTransactionType type, String description, String amount) {
        return existing(externalId, type, description, amount, LocalDate.of(2026, 8, 18), null);
    }

    private FinancialTransaction existing(
            String externalId, FinancialTransactionType type, String description, String amount,
            LocalDate date, String documentNumber) {
        FinancialTransaction transaction = new FinancialTransaction();
        transaction.setId(UUID.randomUUID());
        transaction.setExternalId(externalId);
        transaction.setType(type);
        transaction.setExpectedAmount(new BigDecimal(amount));
        transaction.setSettlementDate(date);
        transaction.setRawDescription(description);
        transaction.setDocumentNumber(documentNumber);
        return transaction;
    }

    private MockMultipartFile ofxFile(
            String fitid, String datePosted, String amount, String memo, String checkNumber) {
        String transaction = """
                <STMTTRN>
                <TRNTYPE>%s
                <DTPOSTED>%s
                <TRNAMT>%s
                <FITID>%s
                <CHECKNUM>%s
                <MEMO>%s
                </STMTTRN>
                """.formatted(amount.startsWith("-") ? "DEBIT" : "CREDIT", datePosted, amount,
                fitid, checkNumber == null ? "" : checkNumber, memo);
        String ofx = minimalOfx().replace(
                minimalOfx().substring(minimalOfx().indexOf("<STMTTRN>"), minimalOfx().lastIndexOf("</STMTTRN>") + 10),
                transaction);
        return new MockMultipartFile("file", "bradesco.ofx", "application/x-ofx",
                ofx.getBytes(StandardCharsets.UTF_8));
    }

    private MockMultipartFile ofxFile() {
        return new MockMultipartFile(
                "file", "bradesco.ofx", "application/x-ofx",
                minimalOfx().getBytes(StandardCharsets.UTF_8));
    }

    private String minimalOfx() {

        return """
                OFXHEADER:100
                DATA:OFXSGML
                VERSION:102
                SECURITY:NONE
                ENCODING:USASCII
                CHARSET:1252
                COMPRESSION:NONE
                OLDFILEUID:NONE
                NEWFILEUID:NONE

                <OFX>
                <SIGNONMSGSRSV1>
                <SONRS>
                <STATUS>
                <CODE>0
                <SEVERITY>INFO
                </STATUS>
                <DTSERVER>20260818120000
                <LANGUAGE>POR
                </SONRS>
                </SIGNONMSGSRSV1>

                <BANKMSGSRSV1>
                <STMTTRNRS>
                <TRNUID>1
                <STATUS>
                <CODE>0
                <SEVERITY>INFO
                </STATUS>

                <STMTRS>
                <CURDEF>BRL

                <BANKACCTFROM>
                <BANKID>260
                <ACCTID>123456
                <ACCTTYPE>CHECKING
                </BANKACCTFROM>

                <BANKTRANLIST>
                <DTSTART>20260818000000
                <DTEND>20260818235959

                <STMTTRN>
                <TRNTYPE>CREDIT
                <DTPOSTED>20260818120000
                <TRNAMT>50.00
                <FITID>pix-credit-123
                <MEMO>Valor adicionado para Pix no Credito
                </STMTTRN>

                <STMTTRN>
                <TRNTYPE>DEBIT
                <DTPOSTED>20260818120000
                <TRNAMT>-50.00
                <FITID>pix-credit-123:reversal
                <MEMO>Transferencia enviada pelo Pix
                </STMTTRN>

                </BANKTRANLIST>

                <LEDGERBAL>
                <BALAMT>0.00
                <DTASOF>20260818120000
                </LEDGERBAL>

                </STMTRS>
                </STMTTRNRS>
                </BANKMSGSRSV1>
                </OFX>
                """;
    }
}
