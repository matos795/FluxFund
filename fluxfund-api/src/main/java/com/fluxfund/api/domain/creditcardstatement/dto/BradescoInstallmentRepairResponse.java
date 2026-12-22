package com.fluxfund.api.domain.creditcardstatement.dto;

import java.util.List;
import java.util.UUID;

public record BradescoInstallmentRepairResponse(
        int repairedCount,
        int skippedCount,
        List<UUID> repairedTransactionIds,
        List<UUID> skippedTransactionIds) {
}
