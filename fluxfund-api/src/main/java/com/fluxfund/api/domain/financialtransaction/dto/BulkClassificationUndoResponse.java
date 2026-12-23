package com.fluxfund.api.domain.financialtransaction.dto;

import java.util.List;
import java.util.UUID;

public record BulkClassificationUndoResponse(
        int undoneCount,
        int removedAllocationCount,
        List<UUID> transactionIds) {
}
