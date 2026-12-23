package com.fluxfund.api.domain.closingdossier.service;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fluxfund.api.domain.audit.AuditAction;
import com.fluxfund.api.domain.audit.AuditEntityType;
import com.fluxfund.api.domain.audit.service.AuditLogService;
import com.fluxfund.api.domain.closingdossier.ClosingDossierArchive;
import com.fluxfund.api.domain.closingdossier.dto.ClosingDossierArchiveFile;
import com.fluxfund.api.domain.closingdossier.dto.ClosingDossierArchiveResponse;
import com.fluxfund.api.domain.closingdossier.dto.ClosingDossierPreviewRequest;
import com.fluxfund.api.domain.closingdossier.repository.ClosingDossierArchiveRepository;
import com.fluxfund.api.domain.organization.repository.OrganizationRepository;
import com.fluxfund.api.security.OrganizationAccessService;
import com.fluxfund.api.shared.exception.BusinessException;
import com.fluxfund.api.shared.exception.ResourceNotFoundException;
import com.fluxfund.api.shared.storage.LocalFileStorageService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class ClosingDossierArchiveService {

    private final ClosingDossierArchiveRepository repository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationAccessService organizationAccessService;
    private final LocalFileStorageService storageService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    public ClosingDossierArchiveResponse archive(
            UUID organizationId,
            ClosingDossierPreviewRequest request,
            byte[] pdf) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        UUID archiveId = UUID.randomUUID();
        String filename = "dossie-fechamento-%s-a-%s.pdf"
                .formatted(request.periodStartDate(), request.periodEndDate());
        String storageKey = "organizations/%s/closing-dossiers/%s.pdf"
                .formatted(organizationId, archiveId);

        ClosingDossierArchive archive = new ClosingDossierArchive();
        archive.setId(archiveId);
        archive.setOrganization(organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Organization not found")));
        archive.setPeriodStartDate(request.periodStartDate());
        archive.setPeriodEndDate(request.periodEndDate());
        archive.setOriginalFilename(filename);
        archive.setContentType("application/pdf");
        archive.setSizeBytes(pdf.length);
        archive.setStorageKey(storageKey);
        archive.setAccountCount(request.accountIds().size());
        archive.setConfigurationJson(serialize(request));

        storageService.save(storageKey, new ByteArrayInputStream(pdf));
        try {
            repository.saveAndFlush(archive);
        } catch (RuntimeException exception) {
            storageService.delete(storageKey);
            throw exception;
        }
        auditLogService.record(
                organizationId,
                AuditEntityType.CLOSING_DOSSIER,
                archiveId,
                AuditAction.ARCHIVE_CLOSING_DOSSIER,
                "Closing dossier archived from " + request.periodStartDate() + " to " + request.periodEndDate());
        return toResponse(archive);
    }

    @Transactional(readOnly = true)
    public Page<ClosingDossierArchiveResponse> findLibrary(
            UUID organizationId,
            LocalDate periodStart,
            LocalDate periodEnd,
            Pageable pageable) {
        organizationAccessService.requireReadAccess(organizationId);
        if (periodStart != null && periodEnd != null && periodEnd.isBefore(periodStart)) {
            throw new BusinessException("Period end date cannot be before period start date");
        }
        return repository.findLibrary(organizationId, periodStart, periodEnd, pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ClosingDossierArchiveFile download(UUID organizationId, UUID archiveId) {
        organizationAccessService.requireReadAccess(organizationId);
        ClosingDossierArchive archive = find(organizationId, archiveId);
        return new ClosingDossierArchiveFile(
                archive.getOriginalFilename(),
                archive.getContentType(),
                storageService.read(archive.getStorageKey()));
    }

    public void delete(UUID organizationId, UUID archiveId) {
        organizationAccessService.requireFinanceWriteAccess(organizationId);
        ClosingDossierArchive archive = find(organizationId, archiveId);
        storageService.delete(archive.getStorageKey());
        repository.delete(archive);
        auditLogService.record(
                organizationId,
                AuditEntityType.CLOSING_DOSSIER,
                archiveId,
                AuditAction.DELETE_CLOSING_DOSSIER_ARCHIVE,
                "Archived closing dossier deleted: " + archive.getOriginalFilename());
    }

    private ClosingDossierArchive find(UUID organizationId, UUID archiveId) {
        return repository.findByIdAndOrganizationId(archiveId, organizationId)
                .orElseThrow(() -> new ResourceNotFoundException("Closing dossier archive not found"));
    }

    private String serialize(ClosingDossierPreviewRequest request) {
        try {
            return objectMapper.writeValueAsString(request);
        } catch (JsonProcessingException exception) {
            throw new BusinessException("Could not archive closing dossier configuration");
        }
    }

    private ClosingDossierArchiveResponse toResponse(ClosingDossierArchive archive) {
        return new ClosingDossierArchiveResponse(
                archive.getId(), archive.getPeriodStartDate(), archive.getPeriodEndDate(),
                archive.getOriginalFilename(), archive.getSizeBytes(), archive.getAccountCount(),
                archive.getCreatedAt());
    }
}
