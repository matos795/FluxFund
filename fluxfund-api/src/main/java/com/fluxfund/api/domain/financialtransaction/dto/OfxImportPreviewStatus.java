package com.fluxfund.api.domain.financialtransaction.dto;

public enum OfxImportPreviewStatus {
    NEW,
    EXACT_DUPLICATE,
    EXTERNAL_ID_COLLISION,
    POSSIBLE_DUPLICATE
}
