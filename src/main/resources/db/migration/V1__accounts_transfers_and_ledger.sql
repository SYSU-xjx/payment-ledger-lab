CREATE TABLE accounts (
    id UUID PRIMARY KEY,
    currency CHAR(3) NOT NULL CHECK (currency IN ('HKD', 'USD', 'JPY')),
    account_type VARCHAR(16) NOT NULL CHECK (account_type IN ('CUSTOMER', 'SYSTEM')),
    balance_minor BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (account_type = 'SYSTEM' OR balance_minor >= 0)
);

CREATE TABLE transfers (
    id UUID PRIMARY KEY,
    transaction_type VARCHAR(16) NOT NULL CHECK (transaction_type IN ('DEPOSIT', 'TRANSFER')),
    from_account_id UUID NOT NULL REFERENCES accounts(id),
    to_account_id UUID NOT NULL REFERENCES accounts(id),
    currency CHAR(3) NOT NULL CHECK (currency IN ('HKD', 'USD', 'JPY')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor > 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    failure_code VARCHAR(40),
    caller_id VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash CHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (caller_id, idempotency_key),
    CHECK (from_account_id <> to_account_id)
);

CREATE TABLE ledger_entries (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaction_id UUID NOT NULL REFERENCES transfers(id),
    account_id UUID NOT NULL REFERENCES accounts(id),
    currency CHAR(3) NOT NULL CHECK (currency IN ('HKD', 'USD', 'JPY')),
    amount_minor BIGINT NOT NULL CHECK (amount_minor <> 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ledger_entries_account_created_idx ON ledger_entries (account_id, created_at DESC, id DESC);
CREATE INDEX transfers_created_idx ON transfers (created_at DESC);

INSERT INTO accounts (id, currency, account_type) VALUES
    ('00000000-0000-0000-0000-000000000001', 'HKD', 'SYSTEM'),
    ('00000000-0000-0000-0000-000000000002', 'USD', 'SYSTEM'),
    ('00000000-0000-0000-0000-000000000003', 'JPY', 'SYSTEM');
