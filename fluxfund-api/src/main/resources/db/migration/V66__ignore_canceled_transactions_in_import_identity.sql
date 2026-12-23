DROP INDEX IF EXISTS uk_financial_transaction_import_identity;

CREATE UNIQUE INDEX uk_financial_transaction_import_identity
ON financial_transaction (organization_id, account_id, source, import_identity_key)
WHERE import_identity_key IS NOT NULL
  AND status <> 'CANCELED';
