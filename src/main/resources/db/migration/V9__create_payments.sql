-- One payment per order: a failed payment cancels the order, so there is never a second attempt.
CREATE TABLE payments
(
    id                      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                BIGINT         NOT NULL REFERENCES orders (id),
    method                  VARCHAR(20)    NOT NULL,
    -- Copied from the order when the payment starts; the client never sends the amount.
    amount                  NUMERIC(12, 2) NOT NULL,
    status                  VARCHAR(20)    NOT NULL,
    -- The provider's id for this payment; webhooks refer to it.
    provider_transaction_id VARCHAR(100)   NOT NULL,
    -- Where the customer goes to pay (the provider's hosted payment page).
    checkout_url            VARCHAR(500)   NOT NULL,
    failure_reason          VARCHAR(255),
    paid_at                 TIMESTAMPTZ,
    -- Optimistic locking: the provider may deliver the same webhook twice at the same moment.
    version                 BIGINT         NOT NULL DEFAULT 0,
    created_at              TIMESTAMPTZ    NOT NULL,
    updated_at              TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uk_payments_order_id UNIQUE (order_id),
    CONSTRAINT uk_payments_provider_transaction_id UNIQUE (provider_transaction_id),
    CONSTRAINT ck_payments_method CHECK (method IN ('CARD', 'BANK_TRANSFER', 'E_WALLET')),
    CONSTRAINT ck_payments_status CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT ck_payments_amount CHECK (amount > 0)
);

-- The payment-timeout job looks for old unpaid orders.
CREATE INDEX idx_orders_status_created_at ON orders (status, created_at);
DROP INDEX idx_orders_status; -- covered by the new index (status is its first column)
