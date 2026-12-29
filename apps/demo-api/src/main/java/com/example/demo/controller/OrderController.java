package com.example.demo.controller;

import com.example.demo.common.InMemoryStore;
import com.example.demo.model.OrderModels.Order;
import com.example.demo.model.OrderModels.OrderItem;
import com.example.demo.model.OrderModels.OrderRequest;
import com.example.demo.model.OrderModels.OrderStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@Tag(name = "Orders", description = "Order lifecycle")
@SecurityRequirement(name = "bearerAuth")
public class OrderController {

    private final InMemoryStore<Order> store = new InMemoryStore<>("Order");

    public OrderController() {
        add(1, List.of(new OrderItem(1, 2, new BigDecimal("19.99"))));
        add(2, List.of(new OrderItem(2, 1, new BigDecimal("32.00"))));
    }

    private Order add(long userId, List<OrderItem> items) {
        return store.create(id -> new Order(id, userId, items, total(items), OrderStatus.CREATED, Instant.now()));
    }

    private static BigDecimal total(List<OrderItem> items) {
        return items.stream()
                .map(i -> (i.unitPrice() == null ? BigDecimal.ZERO : i.unitPrice()).multiply(BigDecimal.valueOf(i.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Order withStatus(long id, OrderStatus status) {
        Order o = store.get(id);
        return store.replace(id, new Order(id, o.userId(), o.items(), o.total(), status, o.createdAt()));
    }

    @GetMapping
    @Operation(summary = "List orders")
    public List<Order> list(@RequestParam(required = false) OrderStatus status) {
        return store.all().stream().filter(o -> status == null || o.status() == status).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an order by id")
    public Order get(@PathVariable long id) {
        return store.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Place an order")
    public Order create(@Valid @RequestBody OrderRequest request,
                        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return add(request.userId(), request.items());
    }

    @GetMapping("/user/{userId}")
    @Operation(summary = "Orders for a user")
    public List<Order> forUser(@PathVariable long userId) {
        return store.all().stream().filter(o -> o.userId() == userId).toList();
    }

    @GetMapping("/{id}/items")
    @Operation(summary = "Items in an order")
    public List<OrderItem> items(@PathVariable long id) {
        return store.get(id).items();
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Set order status")
    public Order setStatus(@PathVariable long id, @RequestParam OrderStatus status) {
        return withStatus(id, status);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel an order")
    public Order cancel(@PathVariable long id) {
        return withStatus(id, OrderStatus.CANCELLED);
    }

    @PostMapping("/{id}/ship")
    @Operation(summary = "Mark an order as shipped")
    public Order ship(@PathVariable long id) {
        return withStatus(id, OrderStatus.SHIPPED);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an order")
    public void delete(@PathVariable long id) {
        store.delete(id);
    }

    @GetMapping("/revenue")
    @Operation(summary = "Total value of non-cancelled orders")
    public Map<String, BigDecimal> revenue() {
        return Map.of("revenue", store.all().stream()
                .filter(o -> o.status() != OrderStatus.CANCELLED)
                .map(Order::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }
}
