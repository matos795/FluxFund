package com.fluxfund.api.domain.closingdossier.dto;

public record ClosingDossierArchiveFile(
        String filename,
        String contentType,
        byte[] content) {
}
