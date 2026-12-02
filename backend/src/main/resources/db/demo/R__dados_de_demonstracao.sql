DO $demo$
BEGIN
    IF EXISTS (SELECT 1 FROM product WHERE sku = 'CAF-001') THEN
        RETURN;
    END IF;

INSERT INTO supplier (name, contact) VALUES
    ('Distribuidora Horizonte', 'pedidos@horizonte.example'),
    ('Atacado Vila Nova', 'vendas@vilanova.example');

INSERT INTO product (sku, name, unit, minimum) VALUES
    ('CAF-001', 'Café torrado 500 g', 'pct', 2),
    ('ARR-005', 'Arroz tipo 1 · 5 kg', 'pct', 5),
    ('LEI-001', 'Leite integral 1 L', 'un', 8),
    ('FEI-001', 'Feijão carioca 1 kg', 'pct', 4);

WITH adjustments(sku, quantity) AS (VALUES ('ARR-005', 18), ('LEI-001', 8), ('FEI-001', 12)),
updated AS (
    UPDATE product p SET balance = a.quantity FROM adjustments a WHERE p.sku = a.sku
    RETURNING p.id, a.quantity
)
INSERT INTO movement (product_id, type, quantity, reason, responsible)
SELECT id, 'AJUSTE', quantity, 'Saldo inicial de demonstração', 'gerente' FROM updated;

WITH demo_order AS (
    INSERT INTO purchase_order (supplier_id, created_by)
    SELECT id, 'gerente' FROM supplier WHERE name = 'Distribuidora Horizonte' RETURNING id
)
INSERT INTO order_item (order_id, product_id, ordered)
SELECT demo_order.id, product.id, 10 FROM demo_order, product WHERE sku = 'CAF-001';

END
$demo$;
