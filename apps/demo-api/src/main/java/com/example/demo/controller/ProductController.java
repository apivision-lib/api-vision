package com.example.demo.controller;

import com.example.demo.common.InMemoryStore;
import com.example.demo.model.ProductModels.Category;
import com.example.demo.model.ProductModels.Product;
import com.example.demo.model.ProductModels.ProductRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/products")
@Tag(name = "Products", description = "Product catalogue")
public class ProductController {

    private final InMemoryStore<Product> store = new InMemoryStore<>("Product");

    public ProductController() {
        add(new ProductRequest("Wireless Mouse", "2.4 GHz mouse", Category.ELECTRONICS, new BigDecimal("19.99"), 120, List.of("peripheral")));
        add(new ProductRequest("Clean Code", "Programming book", Category.BOOKS, new BigDecimal("32.00"), 40, List.of("software")));
        add(new ProductRequest("Desk Lamp", "LED lamp", Category.HOME, new BigDecimal("24.50"), 3, List.of()));
    }

    private Product add(ProductRequest r) {
        return store.create(id -> from(id, r));
    }

    private static Product from(long id, ProductRequest r) {
        return new Product(id, r.name(), r.description(), r.category(), r.price(), r.stock(),
                r.tags() == null ? List.of() : r.tags());
    }

    @GetMapping
    @Operation(summary = "List products", description = "Filter by category and price range.")
    public List<Product> list(@RequestParam(required = false) Category category,
                              @RequestParam(required = false) BigDecimal minPrice,
                              @RequestParam(required = false) BigDecimal maxPrice) {
        return store.all().stream()
                .filter(p -> category == null || p.category() == category)
                .filter(p -> minPrice == null || p.price().compareTo(minPrice) >= 0)
                .filter(p -> maxPrice == null || p.price().compareTo(maxPrice) <= 0)
                .toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a product by id")
    public Product get(@PathVariable long id) {
        return store.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a product")
    public Product create(@Valid @RequestBody ProductRequest request) {
        return add(request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a product")
    public Product update(@PathVariable long id, @Valid @RequestBody ProductRequest request) {
        return store.replace(id, from(id, request));
    }

    @PatchMapping("/{id}/stock")
    @Operation(summary = "Adjust stock", description = "Positive delta adds stock, negative removes it.")
    public Product adjustStock(@PathVariable long id, @RequestParam int delta) {
        Product p = store.get(id);
        return store.replace(id, new Product(id, p.name(), p.description(), p.category(), p.price(),
                Math.max(0, p.stock() + delta), p.tags()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a product")
    public void delete(@PathVariable long id) {
        store.delete(id);
    }

    @GetMapping("/categories")
    @Operation(summary = "List categories")
    public List<Category> categories() {
        return Arrays.asList(Category.values());
    }

    @GetMapping("/low-stock")
    @Operation(summary = "Products at or below a stock threshold")
    public List<Product> lowStock(@RequestParam(defaultValue = "5") int threshold) {
        return store.all().stream().filter(p -> p.stock() <= threshold).toList();
    }

    @GetMapping("/top")
    @Operation(summary = "Most expensive products")
    public List<Product> top(@Parameter(description = "How many to return") @RequestParam(defaultValue = "3") int limit) {
        return store.all().stream().sorted(Comparator.comparing(Product::price).reversed()).limit(limit).toList();
    }

    @PostMapping(value = "/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Upload a product image", description = "Returns file details; the file is not stored.")
    public Map<String, Object> uploadImage(@PathVariable long id, @RequestPart("file") MultipartFile file) throws IOException {
        store.get(id);
        return Map.of("productId", id, "fileName", String.valueOf(file.getOriginalFilename()), "bytes", file.getBytes().length);
    }
}
