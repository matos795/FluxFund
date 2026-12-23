package com.fluxfund.api.domain.creditcardstatement.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;

public record BradescoInstallmentRepairRequest(
        @NotEmpty List<UUID> transactionIds) {
}
