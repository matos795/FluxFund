package com.fluxfund.api.domain.closingdossier.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.closingdossier.ClosingDossierArchive;
import com.fluxfund.api.domain.closingdossier.dto.ClosingDossierPreviewRequest;
import com.fluxfund.api.domain.closingdossier.repository.ClosingDossierArchiveRepository;
import com.fluxfund.api.domain.organization.Organization;
import com.fluxfund.api.domain.organization.repository.OrganizationRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.storage.LocalFileStorageService;

@ExtendWith(MockitoExtension.class)
class ClosingDossierArchiveServiceTest {

    @Mock private ClosingDossierArchiveRepository repository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private OrganizationAccessService organizationAccessService;
    @Mock private LocalFileStorageService storageService;
    @Mock private AuditLogService auditLogService;

    private ClosingDossierArchiveService service;

    @BeforeEach
    void setUp() {
        service = new ClosingDossierArchiveService(
                repository, organizationRepository, organizationAccessService,
                storageService, auditLogService, new ObjectMapper().findAndRegisterModules());
    }

    @Test
    void shouldArchivePdfWithTenantPeriodAndGenerationConfiguration() {
        UUID organizationId = UUID.randomUUID();
        Organization organization = new Organization();
        organization.setId(organizationId);
        UUID accountId = UUID.randomUUID();
        var request = request(accountId);
        byte[] pdf = "%PDF archived".getBytes();
        when(organizationRepository.findById(organizationId)).thenReturn(Optional.of(organization));

        var response = service.archive(organizationId, request, pdf);

        assertThat(response.periodStartDate()).isEqualTo(request.periodStartDate());
        assertThat(response.periodEndDate()).isEqualTo(request.periodEndDate());
        assertThat(response.accountCount()).isEqualTo(1);
        assertThat(response.sizeBytes()).isEqualTo(pdf.length);
        verify(organizationAccessService).requireFinanceWriteAccess(organizationId);
        verify(storageService).save(startsWith("organizations/" + organizationId + "/closing-dossiers/"), any(InputStream.class));
        verify(repository).saveAndFlush(any(ClosingDossierArchive.class));
        verify(auditLogService).record(
                org.mockito.ArgumentMatchers.eq(organizationId),
                org.mockito.ArgumentMatchers.eq(AuditEntityType.CLOSING_DOSSIER),
                any(UUID.class),
                org.mockito.ArgumentMatchers.eq(AuditAction.ARCHIVE_CLOSING_DOSSIER),
                any(String.class));
    }

    @Test
    void shouldAlwaysScopeArchiveDownloadToOrganization() {
        UUID organizationId = UUID.randomUUID();
        UUID archiveId = UUID.randomUUID();
        ClosingDossierArchive archive = new ClosingDossierArchive();
        archive.setId(archiveId);
        archive.setOriginalFilename("dossie.pdf");
        archive.setContentType("application/pdf");
        archive.setStorageKey("organizations/scoped/dossie.pdf");
        when(repository.findByIdAndOrganizationId(archiveId, organizationId))
                .thenReturn(Optional.of(archive));
        when(storageService.read(archive.getStorageKey())).thenReturn(new byte[] { 1, 2, 3 });

        var file = service.download(organizationId, archiveId);

        assertThat(file.content()).containsExactly(1, 2, 3);
        verify(organizationAccessService).requireReadAccess(organizationId);
        verify(repository).findByIdAndOrganizationId(archiveId, organizationId);
    }

    private ClosingDossierPreviewRequest request(UUID accountId) {
        return new ClosingDossierPreviewRequest(
                LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), List.of(accountId),
                false, true, true, false, true, true, true, true);
    }
}
