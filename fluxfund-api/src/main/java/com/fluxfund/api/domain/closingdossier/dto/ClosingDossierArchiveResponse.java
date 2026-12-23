package com.fluxfund.api.domain.closingdossier.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record ClosingDossierArchiveResponse(
        UUID id,
        LocalDate periodStartDate,
        LocalDate periodEndDate,
        String originalFilename,
        long sizeBytes,
        int accountCount,
        OffsetDateTime createdAt) {
}
