package br.com.giro.estoque;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import static br.com.giro.estoque.ApiErrors.missing;
import static br.com.giro.estoque.Model.*;

@Repository
class InventoryQueries {
    private static final String ORDERS = """
            SELECT o.id, o.supplier_id, s.name AS supplier_name, o.status, o.created_at, o.created_by
            FROM purchase_order o JOIN supplier s ON s.id = o.supplier_id
            """;
    private static final String MOVEMENTS = """
            SELECT m.id, m.product_id, p.sku, p.name AS product_name, m.type, m.quantity,
                   m.reason, m.responsible, m.created_at, r.order_id, r.id AS receipt_id, ri.order_item_id
            FROM movement m JOIN product p ON p.id = m.product_id
            LEFT JOIN receipt_item ri ON ri.id = m.receipt_item_id
            LEFT JOIN receipt r ON r.id = ri.receipt_id
            """;

    private final JdbcClient jdbc;

    InventoryQueries(JdbcClient jdbc) { this.jdbc = jdbc; }

    Page<Product> products(String query, boolean low, int page, int size) {
        var rows = jdbc.sql("""
                SELECT id, sku, name, unit, minimum, balance FROM product
                WHERE (position(lower(:query) in lower(name)) > 0 OR position(lower(:query) in lower(sku)) > 0)
                  AND (NOT :low OR balance <= minimum)
                ORDER BY name, id LIMIT :limit OFFSET :offset
                """).param("query", query.strip()).param("low", low)
                .param("limit", size + 1).param("offset", (long) page * size).query(Product.class).list();
        return Page.of(rows, page, size);
    }

    Page<Supplier> suppliers(String query, int page, int size) {
        var rows = jdbc.sql("""
                SELECT id, name, contact FROM supplier
                WHERE position(lower(:query) in lower(name)) > 0 OR position(lower(:query) in lower(contact)) > 0
                ORDER BY name, id LIMIT :limit OFFSET :offset
                """).param("query", query.strip()).param("limit", size + 1)
                .param("offset", (long) page * size).query(Supplier.class).list();
        return Page.of(rows, page, size);
    }

    Page<OrderSummary> orders(String query, OrderStatus status, int page, int size) {
        var rows = jdbc.sql(ORDERS + """
                WHERE (:status = '' OR o.status = :status)
                  AND (:query = '' OR position(lower(:query) in lower(s.name)) > 0 OR cast(o.id AS text) = :query)
                ORDER BY o.id DESC LIMIT :limit OFFSET :offset
                """).param("query", query.strip().replaceFirst("^#", ""))
                .param("status", status == null ? "" : status.name())
                .param("limit", size + 1).param("offset", (long) page * size).query(OrderSummary.class).list();
        return Page.of(rows, page, size);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    OrderDetail order(long id) {
        var order = jdbc.sql(ORDERS + " WHERE o.id = :id").param("id", id).query(OrderSummary.class)
                .optional().orElseThrow(() -> missing("Pedido não encontrado."));
        var items = jdbc.sql("""
                SELECT i.id, i.product_id, p.sku, p.name AS product_name, p.unit, i.ordered, i.received
                FROM order_item i JOIN product p ON p.id = i.product_id
                WHERE i.order_id = :id ORDER BY i.id
                """).param("id", id).query(OrderItem.class).list();
        return new OrderDetail(order, items);
    }

    Page<Movement> movements(String query, MovementType type, Long productId, int page, int size) {
        var rows = jdbc.sql(MOVEMENTS + """
                WHERE (:type = '' OR m.type = :type)
                  AND (:product = 0 OR m.product_id = :product)
                  AND (:query = '' OR position(lower(:query) in lower(p.name)) > 0
                       OR position(lower(:query) in lower(p.sku)) > 0
                       OR position(lower(:query) in lower(m.responsible)) > 0)
                ORDER BY m.id DESC LIMIT :limit OFFSET :offset
                """).param("query", query.strip()).param("type", type == null ? "" : type.name())
                .param("product", productId == null ? 0L : productId).param("limit", size + 1)
                .param("offset", (long) page * size).query(Movement.class).list();
        return Page.of(rows, page, size);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Overview overview() {
        record Counts(long products, long lowStock, long openOrders, long movements) {}
        var counts = jdbc.sql("""
                SELECT (SELECT count(*) FROM product) AS products,
                       (SELECT count(*) FROM product WHERE balance <= minimum) AS low_stock,
                       (SELECT count(*) FROM purchase_order WHERE status IN ('EMITIDO', 'PARCIALMENTE_RECEBIDO')) AS open_orders,
                       (SELECT count(*) FROM movement) AS movements
                """).query(Counts.class).single();
        return new Overview(counts.products(), counts.lowStock(), counts.openOrders(), counts.movements(),
                products("", true, 0, 5).items(), movements("", null, null, 0, 6).items());
    }
}
