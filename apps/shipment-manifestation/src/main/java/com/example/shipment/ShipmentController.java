package com.example.shipment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ShipmentController {

    public record ShipmentRequest(@NotBlank String origin, @NotBlank String destination, @Positive double weightKg) {
    }

    public record Shipment(long id, String origin, String destination, double weightKg, String status) {
    }

    public record ManifestRequest(@NotBlank String carrier, List<Long> shipmentIds) {
    }

    public record Manifest(long id, String carrier, List<Long> shipmentIds) {
    }

    public record StatusRequest(@NotBlank String status) {
    }

    private final Map<Long, Shipment> shipments = new ConcurrentHashMap<>();
    private final Map<Long, Manifest> manifests = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();

    ShipmentController() {
        for (int i = 1; i <= 20; i++) {
            long id = ids.incrementAndGet();
            shipments.put(id, new Shipment(id, "Chennai", "Singapore", 10 + i, "CREATED"));
        }
        long id = ids.incrementAndGet();
        manifests.put(id, new Manifest(id, "BlueDart", List.of(1L, 2L, 3L)));
    }

    // GET (4)
    @GetMapping("/shipments")
    public List<Shipment> shipments() {
        return shipments.values().stream().sorted(Comparator.comparingLong(Shipment::id)).limit(50).toList();
    }

    @GetMapping("/shipments/{id}")
    public Shipment shipment(@PathVariable long id) {
        return found(shipments.get(id));
    }

    @GetMapping("/manifests")
    public List<Manifest> manifests() {
        return manifests.values().stream().sorted(Comparator.comparingLong(Manifest::id)).limit(50).toList();
    }

    @GetMapping("/manifests/{id}")
    public Manifest manifest(@PathVariable long id) {
        return found(manifests.get(id));
    }

    // POST (3)
    @PostMapping("/shipments")
    @ResponseStatus(HttpStatus.CREATED)
    public Shipment createShipment(@Valid @RequestBody ShipmentRequest request) {
        long id = ids.incrementAndGet();
        Shipment shipment = new Shipment(id, request.origin(), request.destination(), request.weightKg(), "CREATED");
        shipments.put(id, shipment);
        return shipment;
    }

    @PostMapping("/manifests")
    @ResponseStatus(HttpStatus.CREATED)
    public Manifest createManifest(@Valid @RequestBody ManifestRequest request) {
        long id = ids.incrementAndGet();
        Manifest manifest = new Manifest(id, request.carrier(), existing(request.shipmentIds()));
        manifests.put(id, manifest);
        return manifest;
    }

    @PostMapping("/shipments/{id}/dispatch")
    public Shipment dispatch(@PathVariable long id) {
        return setStatus(id, "DISPATCHED");
    }

    // PUT (2)
    @PutMapping("/shipments/{id}")
    public Shipment update(@PathVariable long id, @Valid @RequestBody ShipmentRequest request) {
        return found(shipments.computeIfPresent(id, (key, old) ->
                new Shipment(id, request.origin(), request.destination(), request.weightKg(), old.status())));
    }

    @PutMapping("/shipments/{id}/status")
    public Shipment status(@PathVariable long id, @Valid @RequestBody StatusRequest request) {
        return setStatus(id, request.status());
    }

    // DELETE (1)
    @DeleteMapping("/shipments/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        found(shipments.remove(id));
    }

    private Shipment setStatus(long id, String status) {
        return found(shipments.computeIfPresent(id, (key, old) ->
                new Shipment(id, old.origin(), old.destination(), old.weightKg(), status)));
    }

    private List<Long> existing(List<Long> requested) {
        List<Long> list = requested == null ? List.of() : List.copyOf(requested);
        if (!shipments.keySet().containsAll(list)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown shipment id");
        }
        return list;
    }

    private static <T> T found(T value) {
        if (value == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return value;
    }
}
