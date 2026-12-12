ALTER TABLE accounts ADD COLUMN owner_id VARCHAR(128);
UPDATE accounts SET owner_id = 'local-demo' WHERE account_type = 'CUSTOMER';
ALTER TABLE accounts ADD CONSTRAINT accounts_customer_owner_required
    CHECK (account_type = 'SYSTEM' OR owner_id IS NOT NULL);
CREATE INDEX accounts_owner_idx ON accounts (owner_id, id) WHERE account_type = 'CUSTOMER';

ALTER TABLE transfers DROP CONSTRAINT transfers_transaction_type_check;
ALTER TABLE transfers ADD CONSTRAINT transfers_transaction_type_check
    CHECK (transaction_type IN ('DEPOSIT', 'TRANSFER', 'FX_TRANSFER'));
ALTER TABLE transfers ADD COLUMN target_currency CHAR(3);
ALTER TABLE transfers ADD COLUMN target_amount_minor BIGINT;
ALTER TABLE transfers ADD COLUMN fx_quote_id UUID;
UPDATE transfers SET target_currency = currency, target_amount_minor = amount_minor;
ALTER TABLE transfers ALTER COLUMN target_currency SET NOT NULL;
ALTER TABLE transfers ALTER COLUMN target_amount_minor SET NOT NULL;
ALTER TABLE transfers ADD CONSTRAINT transfers_target_currency_check
    CHECK (target_currency IN ('HKD', 'USD', 'JPY'));
ALTER TABLE transfers ADD CONSTRAINT transfers_target_amount_positive CHECK (target_amount_minor > 0);

CREATE TABLE fx_quotes (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(128) NOT NULL,
    from_account_id UUID NOT NULL REFERENCES accounts(id),
    to_account_id UUID NOT NULL REFERENCES accounts(id),
    source_currency CHAR(3) NOT NULL CHECK (source_currency IN ('HKD', 'USD', 'JPY')),
    target_currency CHAR(3) NOT NULL CHECK (target_currency IN ('HKD', 'USD', 'JPY')),
    source_amount_minor BIGINT NOT NULL CHECK (source_amount_minor > 0),
    target_amount_minor BIGINT NOT NULL CHECK (target_amount_minor > 0),
    rate NUMERIC(24, 12) NOT NULL CHECK (rate > 0),
    provider VARCHAR(64) NOT NULL,
    fetched_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    CHECK (from_account_id <> to_account_id),
    CHECK (source_currency <> target_currency)
);
ALTER TABLE transfers ADD CONSTRAINT transfers_fx_quote_fk FOREIGN KEY (fx_quote_id) REFERENCES fx_quotes(id);
CREATE INDEX fx_quotes_owner_expiry_idx ON fx_quotes (owner_id, expires_at) WHERE used_at IS NULL;
