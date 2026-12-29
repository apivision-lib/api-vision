package com.example.demo.controller;

import com.example.demo.common.InMemoryStore;
import com.example.demo.model.UserModels.Address;
import com.example.demo.model.UserModels.Role;
import com.example.demo.model.UserModels.User;
import com.example.demo.model.UserModels.UserRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@Tag(name = "Users", description = "Manage user accounts")
@SecurityRequirement(name = "bearerAuth")
public class UserController {

    private final InMemoryStore<User> store = new InMemoryStore<>("User");

    public UserController() {
        add(new UserRequest("Asha Rao", "asha@example.com", Role.ADMIN, new Address("1 MG Road", "Bengaluru", "IN", "560001")));
        add(new UserRequest("Ben Cole", "ben@example.com", Role.EDITOR, null));
        add(new UserRequest("Chen Li", "chen@example.com", Role.VIEWER, null));
    }

    private User add(UserRequest r) {
        return store.create(id -> new User(id, r.name(), r.email(), r.role() == null ? Role.VIEWER : r.role(),
                true, r.address(), Instant.now()));
    }

    @GetMapping
    @Operation(summary = "List users", description = "Paginated list, optionally filtered by role.")
    public List<User> list(@RequestParam(required = false) Role role,
                           @RequestParam(defaultValue = "0") int page,
                           @RequestParam(defaultValue = "20") int size) {
        return InMemoryStore.page(store.all().stream().filter(u -> role == null || u.role() == role).toList(), page, size);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a user by id")
    public User get(@PathVariable long id) {
        return store.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a user")
    public User create(@Valid @RequestBody UserRequest request) {
        return add(request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Replace a user")
    public User update(@PathVariable long id, @Valid @RequestBody UserRequest r) {
        User old = store.get(id);
        return store.replace(id, new User(id, r.name(), r.email(), r.role() == null ? old.role() : r.role(),
                old.active(), r.address(), old.createdAt()));
    }

    @PatchMapping("/{id}/role")
    @Operation(summary = "Change a user's role")
    public User changeRole(@PathVariable long id, @RequestParam Role role) {
        User u = store.get(id);
        return store.replace(id, new User(id, u.name(), u.email(), role, u.active(), u.address(), u.createdAt()));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a user")
    public User changeStatus(@PathVariable long id, @RequestParam boolean active) {
        User u = store.get(id);
        return store.replace(id, new User(id, u.name(), u.email(), u.role(), active, u.address(), u.createdAt()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a user")
    public void delete(@PathVariable long id) {
        store.delete(id);
    }

    @GetMapping("/search")
    @Operation(summary = "Search users by name or email")
    public List<User> search(@RequestParam String q) {
        String needle = q.toLowerCase();
        return store.all().stream()
                .filter(u -> u.name().toLowerCase().contains(needle) || u.email().toLowerCase().contains(needle))
                .toList();
    }

    @GetMapping("/stats")
    @Operation(summary = "Count users per role")
    public Map<Role, Long> stats() {
        return Arrays.stream(Role.values()).collect(Collectors.toMap(role -> role,
                role -> store.all().stream().filter(u -> u.role() == role).count()));
    }

    @Deprecated
    @GetMapping("/by-email")
    @Operation(summary = "Find users by exact email", description = "Deprecated: use /search.")
    public List<User> byEmail(@RequestParam String email) {
        return store.all().stream().filter(u -> u.email().equalsIgnoreCase(email)).toList();
    }
}
