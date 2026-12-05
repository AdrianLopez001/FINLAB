-- Pix: money moves from one account to another. Each transfer writes two statement rows:
-- PIX_SENT on the payer's account and PIX_RECEIVED on the payee's, in the same transaction.
ALTER TABLE transactions DROP CONSTRAINT transactions_type_check;
ALTER TABLE transactions ALTER COLUMN type TYPE VARCHAR(20);
ALTER TABLE transactions ADD CONSTRAINT transactions_type_check
    CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'PIX_SENT', 'PIX_RECEIVED'));

-- Only the payer's row carries the form's request id (still UNIQUE); the payee's row has none.
ALTER TABLE transactions ALTER COLUMN request_id DROP NOT NULL;

-- The other side of a Pix, shown in the statement ("Pix to Maria Souza").
ALTER TABLE transactions ADD COLUMN counterparty VARCHAR(120);
