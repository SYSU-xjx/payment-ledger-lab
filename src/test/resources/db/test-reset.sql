DELETE FROM ledger_entries;
DELETE FROM transfers;
DELETE FROM fx_quotes;
DELETE FROM accounts WHERE account_type = 'CUSTOMER';
UPDATE accounts SET balance_minor = 0 WHERE account_type = 'SYSTEM';
