ALTER TABLE financial_transaction
ADD COLUMN import_identity_key VARCHAR(64);

ALTER TABLE financial_transaction
DROP CONSTRAINT IF EXISTS uk_financial_transaction_ofx_external_id;

DROP INDEX IF EXISTS uk_ft_external_id_without_statement;

CREATE UNIQUE INDEX uk_financial_transaction_import_identity
ON financial_transaction (organization_id, account_id, source, import_identity_key)
WHERE import_identity_key IS NOT NULL;
