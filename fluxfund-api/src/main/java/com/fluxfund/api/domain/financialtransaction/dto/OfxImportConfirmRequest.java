package com.fluxfund.api.domain.financialtransaction.dto;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.NotNull;

public record OfxImportConfirmRequest(
        @NotNull LocalDate periodStart,
        @NotNull LocalDate periodEnd,
        List<String> selectedExternalIds,
        List<String> confirmedPossibleDuplicateExternalIds,
        List<String> confirmedExternalIdCollisionExternalIds,
        List<String> confirmedOutsidePeriodExternalIds) {
}
