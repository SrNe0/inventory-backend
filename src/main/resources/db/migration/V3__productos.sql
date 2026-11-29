CREATE TABLE product (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sku VARCHAR(50) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    price NUMERIC(12, 2) NOT NULL,
    stock INTEGER NOT NULL,
    min_stock INTEGER NOT NULL DEFAULT 0,
    image_url VARCHAR(500),
    category_id BIGINT NOT NULL REFERENCES category (id) ON DELETE RESTRICT,
    active BOOLEAN NOT NULL DEFAULT true,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_product_price CHECK (price >= 0),
    CONSTRAINT ck_product_stock CHECK (stock >= 0),
    CONSTRAINT ck_product_min_stock CHECK (min_stock >= 0)
);

CREATE UNIQUE INDEX uk_product_sku ON product (sku);

CREATE INDEX ix_product_category_id ON product (category_id);

-- Nota de diseño: no hay índice por nombre. El filtro ILIKE '%texto%' no usa un
-- índice B-tree; si el catálogo crece, se evaluará pg_trgm.
