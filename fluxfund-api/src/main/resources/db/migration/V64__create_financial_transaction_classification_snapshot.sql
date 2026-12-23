CREATE TABLE financial_transaction_classification_snapshot (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    financial_transaction_id UUID NOT NULL,
    original_status VARCHAR(50) NOT NULL,
    original_type VARCHAR(50) NOT NULL,
    original_due_date DATE,
    original_settlement_date DATE,
    original_expected_amount NUMERIC(15, 2) NOT NULL,
    original_settled_amount NUMERIC(15, 2),
    original_interest_amount NUMERIC(15, 2) NOT NULL,
    original_discount_amount NUMERIC(15, 2) NOT NULL,
    original_description TEXT,
    original_document_number VARCHAR(255),
    original_fiscal_document_policy VARCHAR(50) NOT NULL,
    original_fiscal_document_note VARCHAR(500),
    original_classified_at TIMESTAMP,
    original_transfer_direction VARCHAR(20),
    original_transfer_group_id UUID,
    original_transfer_counterparty_account_id UUID,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP,
    CONSTRAINT uq_financial_transaction_classification_snapshot_transaction
        UNIQUE (financial_transaction_id),
    CONSTRAINT fk_classification_snapshot_organization
        FOREIGN KEY (organization_id) REFERENCES organization(id),
    CONSTRAINT fk_classification_snapshot_transaction
        FOREIGN KEY (financial_transaction_id) REFERENCES financial_transaction(id) ON DELETE CASCADE,
    CONSTRAINT fk_classification_snapshot_counterparty_account
        FOREIGN KEY (original_transfer_counterparty_account_id) REFERENCES account(id)
);

CREATE INDEX idx_classification_snapshot_organization
    ON financial_transaction_classification_snapshot(organization_id);
