CREATE TABLE closing_dossier_archive (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    period_start_date DATE NOT NULL,
    period_end_date DATE NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    storage_key VARCHAR(500) NOT NULL,
    account_count INTEGER NOT NULL,
    configuration_json TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_closing_dossier_archive_organization
        FOREIGN KEY (organization_id) REFERENCES organization(id),
    CONSTRAINT ck_closing_dossier_archive_period
        CHECK (period_end_date >= period_start_date),
    CONSTRAINT uk_closing_dossier_archive_storage_key
        UNIQUE (storage_key)
);

CREATE INDEX idx_closing_dossier_archive_org_period
    ON closing_dossier_archive (organization_id, period_end_date DESC, period_start_date DESC);
