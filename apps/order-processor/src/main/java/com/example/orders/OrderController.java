package com.example.orders;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    public record OrderRequest(@NotBlank String product, @Min(1) int quantity) {
    }

    public record Order(long id, String product, int quantity, String status) {
    }

    private final Map<Long, Order> orders = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    OrderController() {
        for (int i = 1; i <= 20; i++) {
            create(new OrderRequest("Item " + i, i));
        }
    }

    @GetMapping
    public List<Order> list() {
        return orders.values().stream().sorted(Comparator.comparingLong(Order::id)).limit(50).toList();
    }

    @GetMapping("/{id}")
    public Order get(@PathVariable long id) {
        return found(orders.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Order create(@Valid @RequestBody OrderRequest request) {
        long id = ids.incrementAndGet();
        Order order = new Order(id, request.product(), request.quantity(), "NEW");
        orders.put(id, order);
        return order;
    }

    @PostMapping("/{id}/process")
    public Order process(@PathVariable long id) {
        return found(orders.computeIfPresent(id, (key, old) ->
                new Order(id, old.product(), old.quantity(), "PROCESSED")));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        found(orders.remove(id));
    }

    private static <T> T found(T value) {
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return value;
    }
}
