ALTER TABLE financial_transaction
    ADD COLUMN original_purchase_date DATE;

ALTER TABLE import_batch
    DROP CONSTRAINT ck_import_batch_source_type;

ALTER TABLE import_batch
    ADD CONSTRAINT ck_import_batch_source_type
        CHECK (source_type IN ('OFX', 'CSV', 'CREDIT_CARD_XLSX'));
