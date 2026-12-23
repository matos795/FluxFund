package com.fluxfund.api.domain.financialtransaction.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

public record OfxImportPreviewItem(
        String externalId,
        LocalDate date,
        BigDecimal signedAmount,
        String description,
        String documentNumber,
        OfxImportPreviewStatus status,
        boolean outsideSelectedPeriod,
        boolean selectedByDefault,
        String suspicionReason,
        OfxImportPreviewExistingTransaction existingTransaction) {
}
