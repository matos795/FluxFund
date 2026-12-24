package com.fluxfund.api.domain.financialtransaction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.fluxfund.api.domain.account.Account;
import com.fluxfund.api.domain.account.repository.AccountRepository;
import com.fluxfund.api.domain.financialtransaction.FinancialTransaction;
import com.fluxfund.api.domain.financialtransaction.importer.MercadoPagoAccountCsvParser;
import com.fluxfund.api.domain.financialtransaction.repository.FinancialTransactionRepository;
import com.fluxfund.api.domain.importbatch.repository.ImportBatchRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.domain.organization.repository.OrganizationRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.exception.BusinessException;
import com.fluxfund.api.shared.importer.FileImportPreview;
import com.fluxfund.api.shared.importer.ImportProfile;
import com.fluxfund.api.shared.importer.ImportedTransactionRow;

@ExtendWith(MockitoExtension.class)
class FinancialTransactionCsvImportServiceTest {
    @Mock FinancialTransactionRepository transactions;
    @Mock OrganizationRepository organizations;
    @Mock AccountRepository accounts;
    @Mock OrganizationAccessService access;
    @Mock MercadoPagoAccountCsvParser parser;
    @Mock ImportBatchRepository batches;
    @InjectMocks FinancialTransactionCsvImportService service;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();
    private final Account account = new Account();
    private final ImportProfile profile = ImportProfile.MERCADO_PAGO_ACCOUNT_CSV;
    private final MockMultipartFile file = new MockMultipartFile("file", "extrato.csv", "text/csv", new byte[] {1});

    @BeforeEach
    void prepare() {
        when(accounts.findByIdAndOrganizationIdAndActiveTrue(accountId, organizationId)).thenReturn(Optional.of(account));
        when(accounts.findActiveForImport(accountId, organizationId)).thenReturn(Optional.of(account));
        when(organizations.findByIdAndActiveTrue(organizationId)).thenReturn(Optional.of(new Organization()));
        when(parser.parse(file)).thenReturn(List.of(row("old"), row("first"), row("first"), row("last")));
        when(transactions.existsByOrganizationIdAndAccountIdAndExternalId(organizationId, accountId, "old"))
                .thenReturn(true);
        when(transactions.existsByOrganizationIdAndAccountIdAndExternalId(organizationId, accountId, "first"))
                .thenReturn(false);
        when(transactions.existsByOrganizationIdAndAccountIdAndExternalId(organizationId, accountId, "last"))
                .thenReturn(false);
    }

    @Test
    void previewsRepeatedReferencesAndImportsOnlySelectedRow() {
        when(batches.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var preview = service.preview(organizationId, accountId, profile, file);
        assertThat(preview.items()).extracting(FileImportPreview.Item::status)
                .containsExactly(FileImportPreview.Status.DUPLICATE, FileImportPreview.Status.READY,
                        FileImportPreview.Status.DUPLICATE, FileImportPreview.Status.READY);
        verifyNoInteractions(batches);

        var result = service.importCsv(organizationId, accountId, profile, file,
                new FileImportPreview.Selection(preview.version(), List.of(3)));

        assertThat(result.imported()).isEqualTo(1);
        var saved = ArgumentCaptor.forClass(FinancialTransaction.class);
        verify(transactions).save(saved.capture());
        assertThat(saved.getValue().getExternalId()).isEqualTo("last");
    }

    @Test
    void rejectsBlockedAndStaleSelectionsBeforeCreatingBatch() {
        var preview = service.preview(organizationId, accountId, profile, file);
        assertThatThrownBy(() -> service.importCsv(organizationId, accountId, profile, file,
                new FileImportPreview.Selection(preview.version(), List.of(0))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("bloqueado");

        when(transactions.existsByOrganizationIdAndAccountIdAndExternalId(organizationId, accountId, "last"))
                .thenReturn(true);
        assertThatThrownBy(() -> service.importCsv(organizationId, accountId, profile, file,
                new FileImportPreview.Selection(preview.version(), List.of(3))))
                .isInstanceOf(BusinessException.class).hasMessageContaining("nova prévia");
        verifyNoInteractions(batches);
    }

    private ImportedTransactionRow row(String id) {
        return new ImportedTransactionRow(LocalDate.of(2026, 12, 10), "Operação " + id, BigDecimal.TEN, id, id);
    }
}
