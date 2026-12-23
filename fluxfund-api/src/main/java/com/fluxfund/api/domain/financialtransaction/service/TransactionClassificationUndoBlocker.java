package com.fluxfund.api.domain.financialtransaction.service;

public enum TransactionClassificationUndoBlocker {
    NOT_IMPORTED,
    TECHNICAL_MOVEMENT,
    NOT_CLASSIFIED,
    ORIGINAL_STATE_UNAVAILABLE,
    ATTACHMENTS,
    RECEIPTS,
    CREDIT_CARD_PAYMENT,
    PAIRED_TRANSFER,
    CREDIT_CARD_STATEMENT_LOCKED
}
