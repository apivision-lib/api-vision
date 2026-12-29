package com.example.demo.controller;

import com.example.demo.common.InMemoryStore;
import com.example.demo.model.PaymentModels.Method;
import com.example.demo.model.PaymentModels.Payment;
import com.example.demo.model.PaymentModels.PaymentRequest;
import com.example.demo.model.PaymentModels.PaymentStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payments", description = "Simulated payments (no real money moves)")
@SecurityRequirement(name = "apiKey")
public class PaymentController {

    private final InMemoryStore<Payment> store = new InMemoryStore<>("Payment");

    public PaymentController() {
        add(new PaymentRequest(1, new BigDecimal("39.98"), "USD", Method.CARD));
    }

    private Payment add(PaymentRequest r) {
        return store.create(id -> new Payment(id, r.orderId(), r.amount(), r.currency(), r.method(),
                PaymentStatus.PENDING, Instant.now()));
    }

    private Payment withStatus(long id, PaymentStatus status) {
        Payment p = store.get(id);
        return store.replace(id, new Payment(id, p.orderId(), p.amount(), p.currency(), p.method(), status, p.createdAt()));
    }

    @GetMapping
    @Operation(summary = "List payments")
    public List<Payment> list(@RequestParam(required = false) PaymentStatus status) {
        return store.all().stream().filter(p -> status == null || p.status() == status).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a payment by id")
    @ApiResponse(responseCode = "200", description = "Payment found")
    public Payment get(@PathVariable long id) {
        return store.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Initiate a payment")
    public Payment create(@Valid @RequestBody PaymentRequest request) {
        return add(request);
    }

    @PostMapping("/{id}/capture")
    @Operation(summary = "Capture a pending payment")
    public Payment capture(@PathVariable long id) {
        return withStatus(id, PaymentStatus.CAPTURED);
    }

    @PostMapping("/{id}/refund")
    @Operation(summary = "Refund a payment")
    public Payment refund(@PathVariable long id) {
        return withStatus(id, PaymentStatus.REFUNDED);
    }

    @GetMapping("/{id}/status")
    @Operation(summary = "Get payment status")
    public Map<String, PaymentStatus> status(@PathVariable long id) {
        return Map.of("status", store.get(id).status());
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "Payments for an order")
    public List<Payment> forOrder(@PathVariable long orderId) {
        return store.all().stream().filter(p -> p.orderId() == orderId).toList();
    }

    @GetMapping("/methods")
    @Operation(summary = "Supported payment methods")
    public List<Method> methods() {
        return Arrays.asList(Method.values());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a payment record")
    public void delete(@PathVariable long id) {
        store.delete(id);
    }

    @PostMapping("/webhook")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Receive a gateway webhook")
    public Map<String, Object> webhook(@RequestHeader("X-Signature") String signature,
                                       @RequestBody Map<String, Object> payload) {
        return Map.of("received", true, "fields", payload.size());
    }
}
