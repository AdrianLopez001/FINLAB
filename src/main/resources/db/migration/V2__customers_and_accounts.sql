-- Each person who signs up becomes a customer. The password is stored only as a BCrypt hash.
CREATE TABLE customer (
    id            BIGSERIAL    PRIMARY KEY,
    name          VARCHAR(120) NOT NULL,
    cpf           VARCHAR(11)  NOT NULL UNIQUE,
    email         VARCHAR(160) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL
);

-- Accounts now belong to a customer (one account per customer).
-- New accounts get their id from a sequence; the single account from v0.6 (id 1) stays without an owner.
CREATE SEQUENCE account_id_seq START WITH 1000;
ALTER TABLE account ALTER COLUMN id SET DEFAULT nextval('account_id_seq');
ALTER TABLE account ADD COLUMN customer_id BIGINT UNIQUE REFERENCES customer (id);

-- Every statement row belongs to one account. Existing rows were made by account 1.
ALTER TABLE transactions ADD COLUMN account_id BIGINT REFERENCES account (id);
UPDATE transactions SET account_id = 1;
ALTER TABLE transactions ALTER COLUMN account_id SET NOT NULL;
CREATE INDEX transactions_account_idx ON transactions (account_id, id DESC);
