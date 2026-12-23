package com.fluxfund.api.domain.financialtransaction.dto;

import java.time.LocalDate;
import java.util.List;

public record OfxImportPreviewResponse(
        LocalDate selectedPeriodStart,
        LocalDate selectedPeriodEnd,
        LocalDate filePeriodStart,
        LocalDate filePeriodEnd,
        List<OfxImportPreviewItem> items) {
}
