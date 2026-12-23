package com.fluxfund.api.domain.financialtransaction.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record OfxImportPreviewExistingTransaction(
        UUID id,
        LocalDate date,
        BigDecimal signedAmount,
        String description,
        String documentNumber,
        String externalId) {
}
