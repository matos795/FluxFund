package com.fluxfund.api.domain.financialtransaction.dto;

import java.util.List;

public record BulkClassificationUndoCheckResponse(
        int requestedCount,
        int reversibleCount,
        int blockedCount,
        List<ClassificationUndoCheckResponse> items) {
}
