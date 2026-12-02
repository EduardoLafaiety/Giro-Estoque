package br.com.giro.estoque;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

import static br.com.giro.estoque.Model.*;

@RestController
@RequestMapping("/api")
class InventoryApi {
    private final InventoryService inventory;
    private final InventoryQueries queries;

    InventoryApi(InventoryService inventory, InventoryQueries queries) {
        this.inventory = inventory;
        this.queries = queries;
    }

    @GetMapping("/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
    }

    @GetMapping("/me")
    Map<String, String> me(Authentication user) {
        return Map.of("username", user.getName(), "role",
                user.getAuthorities().iterator().next().getAuthority().substring("ROLE_".length()));
    }

    @GetMapping("/overview")
    Overview overview() { return queries.overview(); }

    @GetMapping("/products")
    Page<Product> products(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "false") boolean low,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "12") @Min(1) @Max(100) int size) {
        return queries.products(q, low, page, size);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> product(@Valid @RequestBody ProductInput body) {
        return Map.of("id", inventory.addProduct(body));
    }

    @GetMapping("/suppliers")
    Page<Supplier> suppliers(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "12") @Min(1) @Max(100) int size) {
        return queries.suppliers(q, page, size);
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> supplier(@Valid @RequestBody SupplierInput body) {
        return Map.of("id", inventory.addSupplier(body));
    }

    @GetMapping("/orders")
    Page<OrderSummary> orders(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "12") @Min(1) @Max(100) int size) {
        return queries.orders(q, status, page, size);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> order(@Valid @RequestBody OrderInput body, Authentication user) {
        return Map.of("id", inventory.createOrder(body, user.getName()));
    }

    @GetMapping("/orders/{id}")
    OrderDetail order(@PathVariable long id) { return queries.order(id); }

    @PostMapping("/orders/{id}/issue")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void issue(@PathVariable long id) { inventory.issue(id); }

    @PostMapping("/orders/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable long id) { inventory.cancel(id); }

    @PostMapping("/orders/{id}/receipts")
    ResponseEntity<ReceiptResult> receive(@PathVariable long id, @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody ReceiptInput body, Authentication user) {
        var result = inventory.receive(id, key, body, user.getName());
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED).body(result);
    }

    @GetMapping("/movements")
    Page<Movement> movements(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) MovementType type,
            @RequestParam(required = false) @Min(1) Long productId, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "12") @Min(1) @Max(100) int size) {
        return queries.movements(q, type, productId, page, size);
    }

    @PostMapping("/movements/withdrawals")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> withdraw(@Valid @RequestBody StockInput body, Authentication user) {
        return Map.of("id", inventory.withdraw(body, user.getName()));
    }

    @PostMapping("/movements/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, Long> adjust(@Valid @RequestBody StockInput body, Authentication user) {
        return Map.of("id", inventory.adjust(body, user.getName()));
    }
}
