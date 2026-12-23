package com.fluxfund.api.domain.financialtransaction.dto;

import java.util.UUID;

public record ClassificationUndoResponse(
        UUID transactionId,
        int removedAllocationCount) {
}
