package com.fluxfund.api.domain.financialtransaction.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record BulkClassificationUndoRequest(
        @NotEmpty(message = "Select at least one transaction")
        @Size(max = 50, message = "You can undo at most 50 classifications at once")
        List<UUID> transactionIds) {
}
