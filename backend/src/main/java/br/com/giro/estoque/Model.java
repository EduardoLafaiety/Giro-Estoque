package br.com.giro.estoque;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;

final class Model {
    enum OrderStatus { RASCUNHO, EMITIDO, PARCIALMENTE_RECEBIDO, RECEBIDO, CANCELADO }
    enum MovementType { ENTRADA, SAIDA, AJUSTE }

    record ProductInput(@NotBlank @Size(max = 50) String sku, @NotBlank @Size(max = 120) String name,
                        @NotBlank @Size(max = 30) String unit, @NotNull @PositiveOrZero Integer minimum) {}
    record SupplierInput(@NotBlank @Size(max = 120) String name, @NotBlank @Size(max = 160) String contact) {}
    record OrderLine(@Positive long productId, @Positive int quantity) {}
    record OrderInput(@Positive long supplierId, @NotEmpty @Size(max = 100)
                      List<@NotNull @Valid OrderLine> items) {}
    record ReceiptLine(@Positive long itemId, @Positive int quantity) {}
    record ReceiptInput(@NotEmpty @Size(max = 100) List<@NotNull @Valid ReceiptLine> items) {}
    record StockInput(@Positive long productId, int quantity, @NotBlank @Size(max = 240) String reason) {}

    record Product(long id, String sku, String name, String unit, int minimum, long balance) {
        @JsonProperty public boolean lowStock() { return balance <= minimum; }
    }
    record Supplier(long id, String name, String contact) {}
    record OrderSummary(long id, long supplierId, String supplierName, OrderStatus status,
                        OffsetDateTime createdAt, String createdBy) {}
    record OrderItem(long id, long productId, String sku, String productName, String unit, int ordered, int received) {
        @JsonProperty public int pending() { return ordered - received; }
    }
    record OrderDetail(OrderSummary order, List<OrderItem> items) {}
    record ReceiptResult(long receiptId, boolean replayed) {}
    record Movement(long id, long productId, String sku, String productName, MovementType type,
                    int quantity, String reason, String responsible, OffsetDateTime createdAt,
                    Long orderId, Long receiptId, Long orderItemId) {}
    record Overview(long products, long lowStock, long openOrders, long movements,
                    List<Product> needRestock, List<Movement> recentMovements) {}
    record Page<T>(List<T> items, int page, int size, boolean hasNext) {
        static <T> Page<T> of(List<T> result, int page, int size) {
            return new Page<>(result.subList(0, Math.min(size, result.size())), page, size, result.size() > size);
        }
    }

    private Model() {}
}
