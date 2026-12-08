CREATE TABLE products
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sku            VARCHAR(50)    NOT NULL,
    name           VARCHAR(200)   NOT NULL,
    slug           VARCHAR(220)   NOT NULL,
    description    VARCHAR(5000),
    price          NUMERIC(12, 2) NOT NULL,
    stock_quantity INTEGER        NOT NULL,
    -- No ON DELETE CASCADE: a category/brand that still has products cannot be deleted.
    category_id    BIGINT         NOT NULL REFERENCES categories (id),
    brand_id       BIGINT         NOT NULL REFERENCES brands (id),
    -- Technical specs differ per category (CPU: socket, cores; RAM: type, capacity), so they are stored as JSON.
    specs          JSONB          NOT NULL DEFAULT '{}',
    -- Soft delete: products are hidden (active = false), never removed, so old orders can still point to them.
    active         BOOLEAN        NOT NULL DEFAULT TRUE,
    -- Optimistic locking (JPA @Version): stops two concurrent updates from silently overwriting each other.
    version        BIGINT         NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ    NOT NULL,
    updated_at     TIMESTAMPTZ    NOT NULL,
    CONSTRAINT uk_products_sku UNIQUE (sku),
    CONSTRAINT uk_products_slug UNIQUE (slug),
    CONSTRAINT ck_products_price CHECK (price > 0),
    CONSTRAINT ck_products_stock CHECK (stock_quantity >= 0)
);

CREATE INDEX idx_products_category_id ON products (category_id);
CREATE INDEX idx_products_brand_id ON products (brand_id);

-- Image URLs of a product, in display order (sort_order 0 = main picture).
CREATE TABLE product_images
(
    product_id BIGINT       NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    sort_order INTEGER      NOT NULL,
    url        VARCHAR(500) NOT NULL,
    PRIMARY KEY (product_id, sort_order)
);
