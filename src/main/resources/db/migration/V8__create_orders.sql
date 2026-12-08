-- "order" is a reserved word in SQL, so the table is "orders".
CREATE TABLE orders
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- Public order number shown to the customer (random, so order counts can't be guessed from it).
    order_code     VARCHAR(20)    NOT NULL,
    -- No ON DELETE CASCADE: orders are business records, a user with orders cannot simply be deleted.
    user_id        BIGINT         NOT NULL REFERENCES users (id),
    status         VARCHAR(20)    NOT NULL,
    total_amount   NUMERIC(12, 2) NOT NULL,
    -- Shipping info is copied into the order: changing the profile later must not change where an order went.
    recipient_name VARCHAR(100)   NOT NULL,
    phone          VARCHAR(20)    NOT NULL,
    address_line   VARCHAR(255)   NOT NULL,
    city           VARCHAR(100)   NOT NULL,
    note           VARCHAR(500),
    -- Optimistic locking: e.g. the customer cancelling while the payment marks the order PAID.
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL,
    updated_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uk_orders_order_code UNIQUE (order_code),
    CONSTRAINT ck_orders_status CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'SHIPPING', 'DELIVERED', 'CANCELLED')),
    CONSTRAINT ck_orders_total_amount CHECK (total_amount > 0)
);

-- "My orders, newest first" and the admin filter by status.
CREATE INDEX idx_orders_user_id_created_at ON orders (user_id, created_at DESC);
CREATE INDEX idx_orders_status ON orders (status);

-- Name, SKU and price are copied at checkout, so later catalog changes do not alter past orders.
CREATE TABLE order_items
(
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id     BIGINT         NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    product_id   BIGINT         NOT NULL REFERENCES products (id),
    sku          VARCHAR(50)    NOT NULL,
    product_name VARCHAR(200)   NOT NULL,
    unit_price   NUMERIC(12, 2) NOT NULL,
    quantity     INTEGER        NOT NULL,
    created_at   TIMESTAMPTZ    NOT NULL,
    updated_at   TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uk_order_items_order_product UNIQUE (order_id, product_id),
    CONSTRAINT ck_order_items_unit_price CHECK (unit_price > 0),
    CONSTRAINT ck_order_items_quantity CHECK (quantity > 0)
);

CREATE INDEX idx_order_items_product_id ON order_items (product_id);
