package com.fluxfund.api.domain.attachment.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import com.fluxfund.api.domain.attachment.AttachmentType;

public record AttachmentLibraryItemResponse(
        UUID id,
        AttachmentType type,
        String originalFilename,
        String contentType,
        Long sizeBytes,
        OffsetDateTime uploadedAt,
        UUID transactionId,
        String transactionDescription,
        LocalDate transactionDate,
        UUID accountId,
        String accountName) {
}
