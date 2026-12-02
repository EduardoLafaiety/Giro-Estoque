CREATE TABLE supplier (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(120) NOT NULL,
    contact varchar(160) NOT NULL
);

CREATE TABLE product (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sku varchar(50) NOT NULL UNIQUE CHECK (sku = upper(sku)),
    name varchar(120) NOT NULL,
    unit varchar(30) NOT NULL,
    minimum integer NOT NULL CHECK (minimum >= 0),
    balance bigint NOT NULL DEFAULT 0 CHECK (balance >= 0)
);

CREATE TABLE purchase_order (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id bigint NOT NULL REFERENCES supplier,
    status varchar(28) NOT NULL DEFAULT 'RASCUNHO'
        CHECK (status IN ('RASCUNHO', 'EMITIDO', 'PARCIALMENTE_RECEBIDO', 'RECEBIDO', 'CANCELADO')),
    created_at timestamptz NOT NULL DEFAULT current_timestamp,
    created_by varchar(100) NOT NULL
);

CREATE TABLE order_item (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id bigint NOT NULL REFERENCES purchase_order,
    product_id bigint NOT NULL REFERENCES product,
    ordered integer NOT NULL CHECK (ordered > 0),
    received integer NOT NULL DEFAULT 0 CHECK (received >= 0 AND received <= ordered),
    UNIQUE (order_id, product_id)
);

CREATE TABLE receipt (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id bigint NOT NULL REFERENCES purchase_order,
    request_key uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT current_timestamp,
    created_by varchar(100) NOT NULL,
    UNIQUE (order_id, request_key)
);

CREATE TABLE receipt_item (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    receipt_id bigint NOT NULL REFERENCES receipt,
    order_item_id bigint NOT NULL REFERENCES order_item,
    quantity integer NOT NULL CHECK (quantity > 0),
    UNIQUE (receipt_id, order_item_id)
);

CREATE TABLE movement (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id bigint NOT NULL REFERENCES product,
    type varchar(12) NOT NULL,
    quantity integer NOT NULL,
    reason varchar(240) NOT NULL,
    responsible varchar(100) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT current_timestamp,
    receipt_item_id bigint UNIQUE REFERENCES receipt_item,
    CHECK ((type = 'ENTRADA' AND quantity > 0 AND receipt_item_id IS NOT NULL)
        OR (type = 'SAIDA' AND quantity < 0 AND receipt_item_id IS NULL)
        OR (type = 'AJUSTE' AND quantity <> 0 AND receipt_item_id IS NULL))
);

CREATE INDEX movement_product_history ON movement (product_id, id DESC);
CREATE INDEX purchase_order_status_history ON purchase_order (status, id DESC);
