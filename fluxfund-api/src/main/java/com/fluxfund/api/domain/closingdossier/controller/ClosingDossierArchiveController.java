package com.fluxfund.api.domain.closingdossier.controller;

import static com.fluxfund.api.security.TenantHeaders.ORGANIZATION_ID;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;

import com.fluxfund.api.domain.closingdossier.dto.ClosingDossierArchiveFile;
import com.fluxfund.api.domain.closingdossier.dto.ClosingDossierArchiveResponse;
import com.fluxfund.api.domain.closingdossier.service.ClosingDossierArchiveService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/closing-dossier-archives")
@RequiredArgsConstructor
public class ClosingDossierArchiveController {

    private final ClosingDossierArchiveService service;

    @GetMapping
    public Page<ClosingDossierArchiveResponse> findLibrary(
            @RequestHeader(ORGANIZATION_ID) UUID organizationId,
            @RequestParam(required = false) LocalDate periodStart,
            @RequestParam(required = false) LocalDate periodEnd,
            Pageable pageable) {
        return service.findLibrary(organizationId, periodStart, periodEnd, pageable);
    }

    @GetMapping("/{archiveId}/download")
    public ResponseEntity<byte[]> download(
            @RequestHeader(ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID archiveId) {
        ClosingDossierArchiveFile file = service.download(organizationId, archiveId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.filename(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.content());
    }

    @DeleteMapping("/{archiveId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @RequestHeader(ORGANIZATION_ID) UUID organizationId,
            @PathVariable UUID archiveId) {
        service.delete(organizationId, archiveId);
    }
}
