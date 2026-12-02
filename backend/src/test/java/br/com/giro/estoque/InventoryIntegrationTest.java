package br.com.giro.estoque;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "giro.security.manager-password=gerente-teste", "giro.security.operator-password=operador-teste"
})
@AutoConfigureMockMvc
class InventoryIntegrationTest {
    @Autowired MockMvc api;
    @Autowired ObjectMapper json;
    static PostgreSQLContainer<?> postgres;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        var external = System.getenv("TEST_DB_URL");
        if (external != null && !external.isBlank()) {
            registry.add("spring.datasource.url", () -> external);
            registry.add("spring.datasource.username", () -> System.getenv("TEST_DB_USER"));
            registry.add("spring.datasource.password", () -> System.getenv("TEST_DB_PASSWORD"));
            return;
        }
        postgres = new PostgreSQLContainer<>("postgres:17-alpine");
        postgres.start();
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @org.junit.jupiter.api.AfterAll
    static void stopDatabase() {
        if (postgres != null) postgres.stop();
    }

    @Test
    void receivesFourThenSixAndShowsRestockAfterWithdrawEight() throws Exception {
        var setup = order(10, 2);
        receive(setup, UUID.randomUUID(), 4).andExpect(status().isCreated());
        detail(setup.order()).andExpect(jsonPath("$.order.status").value("PARCIALMENTE_RECEBIDO"))
                .andExpect(jsonPath("$.items[0].ordered").value(10))
                .andExpect(jsonPath("$.items[0].received").value(4)).andExpect(jsonPath("$.items[0].pending").value(6));
        write("/orders/" + setup.order() + "/cancel", "GERENTE", "")
                .andExpect(status().isConflict());
        receive(setup, UUID.randomUUID(), 7).andExpect(status().isConflict());
        api.perform(get("/api/movements").param("productId", "" + setup.product()).with(user("gerente").roles("GERENTE")))
                .andExpect(jsonPath("$.items.length()").value(1));
        receive(setup, UUID.randomUUID(), 6).andExpect(status().isCreated());
        detail(setup.order()).andExpect(jsonPath("$.order.status").value("RECEBIDO"))
                .andExpect(jsonPath("$.items[0].received").value(10)).andExpect(jsonPath("$.items[0].pending").value(0));
        withdraw(setup.product(), 8).andExpect(status().isCreated());
        api.perform(get("/api/products").param("q", setup.sku()).param("low", "true").with(user("gerente").roles("GERENTE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].balance").value(2)).andExpect(jsonPath("$.items[0].lowStock").value(true));
        api.perform(get("/api/movements").param("productId", "" + setup.product()).with(user("gerente").roles("GERENTE")))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].quantity").value(-8))
                .andExpect(jsonPath("$.items[1].quantity").value(6))
                .andExpect(jsonPath("$.items[2].quantity").value(4))
                .andExpect(jsonPath("$.items[1].orderId").value(setup.order()))
                .andExpect(jsonPath("$.items[1].orderItemId").value(setup.line()))
                .andExpect(jsonPath("$.items[1].responsible").value("operador"));
    }

    @Test
    void replaysTheSameReceiptAfterOrderClosesAndRejectsDifferentPayloadForTheSameKey() throws Exception {
        var setup = order(4, 0);
        var key = UUID.randomUUID();
        var first = body(receive(setup, key, 4).andExpect(status().isCreated())).get("receiptId").asLong();
        receive(setup, key, 4).andExpect(status().isOk())
                .andExpect(jsonPath("$.receiptId").value(first)).andExpect(jsonPath("$.replayed").value(true));
        receive(setup, key, 3).andExpect(status().isConflict());
        assertThat(balance(setup.sku())).isEqualTo(4);
        api.perform(get("/api/movements").param("productId", "" + setup.product()).with(user("gerente").roles("GERENTE")))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void rollsBackEarlierItemsWhenALaterItemExceedsItsPendingQuantity() throws Exception {
        var first = order(3, 0);
        var second = order(1, 0);
        long supplier = body(detail(first.order())).at("/order/supplierId").asLong();
        long order = body(write("/orders", "GERENTE", """
                {"supplierId":%d,"items":[{"productId":%d,"quantity":3},{"productId":%d,"quantity":1}]}
                """.formatted(supplier, first.product(), second.product())).andExpect(status().isCreated())).get("id").asLong();
        JsonNode items = body(detail(order)).get("items");
        write("/orders/" + order + "/issue", "GERENTE", "").andExpect(status().isNoContent());
        var key = UUID.randomUUID();
        var payload = """
                {"items":[{"itemId":%d,"quantity":2},{"itemId":%d,"quantity":%d}]}
                """;
        var firstItem = items.get(0).get("id").asLong();
        var secondItem = items.get(1).get("id").asLong();
        receive(order, key, payload.formatted(firstItem, secondItem, 2)).andExpect(status().isConflict());
        detail(order).andExpect(jsonPath("$.order.status").value("EMITIDO"))
                .andExpect(jsonPath("$.items[0].received").value(0)).andExpect(jsonPath("$.items[1].received").value(0));
        assertThat(balance(first.sku())).isZero();
        assertThat(balance(second.sku())).isZero();
        api.perform(get("/api/movements").param("productId", "" + first.product()).with(user("gerente").roles("GERENTE")))
                .andExpect(jsonPath("$.items.length()").value(0));
        receive(order, key, payload.formatted(firstItem, secondItem, 1)).andExpect(status().isCreated());
        assertThat(balance(first.sku())).isEqualTo(2);
        assertThat(balance(second.sku())).isEqualTo(1);
    }

    @Test
    void blocksWithdrawalAboveBalance() throws Exception {
        var setup = order(2, 0);
        receive(setup, UUID.randomUUID(), 2).andExpect(status().isCreated());
        withdraw(setup.product(), 3).andExpect(status().isConflict());
        assertThat(balance(setup.sku())).isEqualTo(2);
        api.perform(get("/api/movements").param("productId", "" + setup.product()).with(user("gerente").roles("GERENTE")))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void allowsOnlyOneConcurrentWithdrawalOfTheLastUnit() throws Exception {
        var setup = order(1, 0);
        receive(setup, UUID.randomUUID(), 1).andExpect(status().isCreated());
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        Callable<Integer> action = () -> {
            ready.countDown();
            if (!go.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("Saídas não iniciadas.");
            return withdraw(setup.product(), 1).andReturn().getResponse().getStatus();
        };
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(action);
            var second = threads.submit(action);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            go.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
        assertThat(balance(setup.sku())).isZero();
        api.perform(get("/api/movements").param("productId", "" + setup.product()).param("type", "SAIDA")
                        .with(user("gerente").roles("GERENTE")))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void restrictsManagerActionsAndRequiresCsrf() throws Exception {
        var setup = order(1, 0);
        write("/orders/" + setup.order() + "/issue", "OPERADOR", "").andExpect(status().isForbidden());
        write("/orders/" + setup.order() + "/cancel", "OPERADOR", "").andExpect(status().isForbidden());
        write("/movements/adjustments", "OPERADOR", stock(setup.product(), 2)).andExpect(status().isForbidden());
        api.perform(post("/api/orders/" + setup.order() + "/cancel").with(user("gerente").roles("GERENTE")))
                .andExpect(status().isForbidden());
        write("/orders/" + setup.order() + "/cancel", "GERENTE", "").andExpect(status().isNoContent());
        write("/orders/" + setup.order() + "/issue", "GERENTE", "").andExpect(status().isConflict());
        receive(setup, UUID.randomUUID(), 1).andExpect(status().isConflict());
    }

    @Test
    void rejectsDuplicateSkuAndFractionalQuantity() throws Exception {
        var setup = order(1, 0);
        write("/products", "GERENTE", "{\"sku\":\"%s\",\"name\":\"Outro\",\"unit\":\"un\",\"minimum\":0}"
                .formatted(setup.sku().toLowerCase(java.util.Locale.ROOT))).andExpect(status().isConflict());
        write("/movements/withdrawals", "OPERADOR", "{\"productId\":%d,\"quantity\":1.5,\"reason\":\"Venda\"}"
                .formatted(setup.product())).andExpect(status().isBadRequest());
    }

    private record Setup(long order, long line, long product, String sku) {}

    private Setup order(int quantity, int minimum) throws Exception {
        var sku = UUID.randomUUID().toString();
        long product = body(write("/products", "GERENTE", """
                {"sku":"%s","name":"Mercadoria teste","unit":"un","minimum":%d}
                """.formatted(sku, minimum)).andExpect(status().isCreated())).get("id").asLong();
        long supplier = body(write("/suppliers", "GERENTE", """
                {"name":"Armazém teste","contact":"teste@example.org"}
                """).andExpect(status().isCreated())).get("id").asLong();
        long order = body(write("/orders", "GERENTE", """
                {"supplierId":%d,"items":[{"productId":%d,"quantity":%d}]}
                """.formatted(supplier, product, quantity)).andExpect(status().isCreated())).get("id").asLong();
        var line = body(detail(order)).at("/items/0/id").asLong();
        write("/orders/" + order + "/issue", "GERENTE", "").andExpect(status().isNoContent());
        return new Setup(order, line, product, sku);
    }

    private ResultActions detail(long order) throws Exception {
        return api.perform(get("/api/orders/" + order).with(user("gerente").roles("GERENTE")))
                .andExpect(status().isOk());
    }

    private ResultActions receive(Setup setup, UUID key, int quantity) throws Exception {
        return receive(setup.order(), key, """
                {"items":[{"itemId":%d,"quantity":%d}]}
                """.formatted(setup.line(), quantity));
    }

    private ResultActions receive(long order, UUID key, String payload) throws Exception {
        return api.perform(post("/api/orders/" + order + "/receipts")
                .with(user("operador").roles("OPERADOR")).with(csrf()).header("Idempotency-Key", key)
                .contentType("application/json").content(payload));
    }

    private ResultActions withdraw(long product, int quantity) throws Exception {
        return write("/movements/withdrawals", "OPERADOR", stock(product, quantity));
    }

    private String stock(long product, int quantity) {
        return "{\"productId\":%d,\"quantity\":%d,\"reason\":\"Venda\"}".formatted(product, quantity);
    }

    private long balance(String sku) throws Exception {
        return body(api.perform(get("/api/products").param("q", sku).with(user("gerente").roles("GERENTE")))
                .andExpect(status().isOk())).at("/items/0/balance").asLong();
    }

    private ResultActions write(String path, String role, String content) throws Exception {
        return api.perform(post("/api" + path).with(user(role.toLowerCase(java.util.Locale.ROOT)).roles(role)).with(csrf())
                .contentType("application/json").content(content));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }
}
