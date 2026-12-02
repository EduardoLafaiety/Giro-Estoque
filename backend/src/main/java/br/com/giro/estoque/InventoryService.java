package br.com.giro.estoque;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static br.com.giro.estoque.ApiErrors.*;
import static br.com.giro.estoque.Model.*;

@Service
class InventoryService {
    private final JdbcClient jdbc;

    InventoryService(JdbcClient jdbc) { this.jdbc = jdbc; }

    long addProduct(ProductInput data) {
        var sku = data.sku().strip().toUpperCase(Locale.ROOT);
        if (sku.length() > 50) {
            throw invalid("O SKU deve ter até 50 caracteres.");
        }
        try {
            return jdbc.sql("""
                    INSERT INTO product (sku, name, unit, minimum)
                    VALUES (:sku, :name, :unit, :minimum) RETURNING id
                    """).param("sku", sku).param("name", data.name().strip()).param("unit", data.unit().strip())
                    .param("minimum", data.minimum()).query(Long.class).single();
        } catch (DuplicateKeyException error) {
            throw conflict("Já existe um produto com esse SKU.");
        }
    }

    long addSupplier(SupplierInput data) {
        return jdbc.sql("INSERT INTO supplier (name, contact) VALUES (:name, :contact) RETURNING id")
                .param("name", data.name().strip()).param("contact", data.contact().strip()).query(Long.class).single();
    }

    @Transactional
    long createOrder(OrderInput data, String actor) {
        jdbc.sql("SELECT id FROM supplier WHERE id = :id").param("id", data.supplierId()).query(Long.class)
                .optional().orElseThrow(() -> missing("Fornecedor não encontrado."));
        var order = jdbc.sql("INSERT INTO purchase_order (supplier_id, created_by) VALUES (:supplier, :actor) RETURNING id")
                .param("supplier", data.supplierId()).param("actor", actor).query(Long.class).single();
        var products = new HashSet<Long>();
        for (var line : data.items()) {
            if (!products.add(line.productId())) {
                throw invalid("Inclua cada produto apenas uma vez no pedido.");
            }
            int added = jdbc.sql("""
                    INSERT INTO order_item (order_id, product_id, ordered)
                    SELECT :order, id, :quantity FROM product WHERE id = :product
                    """).param("order", order).param("quantity", line.quantity()).param("product", line.productId()).update();
            if (added == 0) {
                throw missing("Produto do pedido não encontrado.");
            }
        }
        return order;
    }

    @Transactional
    void issue(long id) {
        if (lockOrder(id) != OrderStatus.RASCUNHO) {
            throw conflict("Apenas pedidos em rascunho podem ser emitidos.");
        }
        setStatus(id, OrderStatus.EMITIDO);
    }

    @Transactional
    void cancel(long id) {
        var status = lockOrder(id);
        if (status != OrderStatus.RASCUNHO && status != OrderStatus.EMITIDO) {
            throw conflict("Só é possível cancelar um rascunho ou pedido emitido sem recebimentos.");
        }
        setStatus(id, OrderStatus.CANCELADO);
    }

    @Transactional
    ReceiptResult receive(long id, UUID requestKey, ReceiptInput data, String actor) {
        var status = lockOrder(id);
        var requested = new TreeMap<Long, Integer>();
        for (var line : data.items()) {
            if (requested.putIfAbsent(line.itemId(), line.quantity()) != null) {
                throw invalid("Informe cada item apenas uma vez no recebimento.");
            }
        }

        var existing = jdbc.sql("SELECT id FROM receipt WHERE order_id = :id AND request_key = :key")
                .param("id", id).param("key", requestKey).query(Long.class).optional();
        if (existing.isPresent()) {
            return replayReceipt(existing.get(), requested);
        }
        if (status != OrderStatus.EMITIDO && status != OrderStatus.PARCIALMENTE_RECEBIDO) {
            throw conflict("O pedido precisa estar emitido e ter itens pendentes para receber mercadoria.");
        }

        long receiptId = jdbc.sql("""
                INSERT INTO receipt (order_id, request_key, created_by) VALUES (:order, :key, :actor) RETURNING id
                """).param("order", id).param("key", requestKey).param("actor", actor).query(Long.class).single();
        // Different orders can share products. Lock them in the same order across receipts.
        var items = jdbc.sql("""
                SELECT id, product_id, ordered, received FROM order_item
                WHERE order_id = :id AND id IN (:items) ORDER BY product_id
                """).param("id", id).param("items", requested.keySet()).query(ReceivingItem.class).list();
        if (items.size() != requested.size()) {
            throw invalid("Todos os itens recebidos devem pertencer ao pedido.");
        }
        for (var item : items) {
            int quantity = requested.get(item.id());
            if (quantity > item.ordered() - item.received()) {
                throw conflict("A quantidade recebida excede o saldo pendente de um item.");
            }
            jdbc.sql("UPDATE order_item SET received = received + :quantity WHERE id = :id")
                    .param("quantity", quantity).param("id", item.id()).update();
            long receiptItem = jdbc.sql("""
                    INSERT INTO receipt_item (receipt_id, order_item_id, quantity)
                    VALUES (:receipt, :item, :quantity) RETURNING id
                    """).param("receipt", receiptId).param("item", item.id()).param("quantity", quantity)
                    .query(Long.class).single();
            move(item.productId(), MovementType.ENTRADA, quantity, "Recebimento do pedido #" + id, actor, receiptItem);
        }

        boolean hasPending = jdbc.sql("SELECT EXISTS (SELECT 1 FROM order_item WHERE order_id = :id AND received < ordered)")
                .param("id", id).query(Boolean.class).single();
        setStatus(id, hasPending ? OrderStatus.PARCIALMENTE_RECEBIDO : OrderStatus.RECEBIDO);
        return new ReceiptResult(receiptId, false);
    }

    private record ReceivingItem(long id, long productId, int ordered, int received) {}

    private ReceiptResult replayReceipt(long id, Map<Long, Integer> requested) {
        var stored = new TreeMap<Long, Integer>();
        jdbc.sql("SELECT order_item_id, quantity FROM receipt_item WHERE receipt_id = :id")
                .param("id", id).query((rs, row) -> stored.put(rs.getLong(1), rs.getInt(2))).list();
        if (!stored.equals(requested)) {
            throw conflict("Esta chave de recebimento já foi usada para quantidades ou itens diferentes.");
        }
        return new ReceiptResult(id, true);
    }

    @Transactional
    long withdraw(StockInput data, String actor) {
        if (data.quantity() <= 0) {
            throw invalid("Informe uma quantidade de saída maior que zero.");
        }
        return move(data.productId(), MovementType.SAIDA, -data.quantity(), data.reason().strip(), actor, null);
    }

    @Transactional
    long adjust(StockInput data, String actor) {
        if (data.quantity() == 0) {
            throw invalid("A quantidade do ajuste deve ser diferente de zero.");
        }
        return move(data.productId(), MovementType.AJUSTE, data.quantity(), data.reason().strip(), actor, null);
    }

    private long move(long product, MovementType type, int quantity, String reason, String actor, Long receiptItem) {
        // PostgreSQL rechecks the balance predicate after waiting for a concurrent update.
        int updated = jdbc.sql("""
                UPDATE product SET balance = balance + :quantity
                WHERE id = :product AND balance + :quantity >= 0
                """).param("product", product).param("quantity", quantity).update();
        if (updated == 0) {
            jdbc.sql("SELECT id FROM product WHERE id = :id").param("id", product).query(Long.class)
                    .optional().orElseThrow(() -> missing("Produto não encontrado."));
            throw conflict("Saldo insuficiente para registrar a movimentação.");
        }
        return jdbc.sql("""
                INSERT INTO movement (product_id, type, quantity, reason, responsible, receipt_item_id)
                VALUES (:product, :type, :quantity, :reason, :actor, :receiptItem) RETURNING id
                """).param("product", product).param("type", type.name()).param("quantity", quantity)
                .param("reason", reason).param("actor", actor).param("receiptItem", receiptItem, java.sql.Types.BIGINT)
                .query(Long.class).single();
    }

    private OrderStatus lockOrder(long id) {
        return jdbc.sql("SELECT status FROM purchase_order WHERE id = :id FOR UPDATE").param("id", id)
                .query(String.class).optional().map(OrderStatus::valueOf)
                .orElseThrow(() -> missing("Pedido não encontrado."));
    }

    private void setStatus(long id, OrderStatus status) {
        jdbc.sql("UPDATE purchase_order SET status = :status WHERE id = :id")
                .param("id", id).param("status", status.name()).update();
    }
}
