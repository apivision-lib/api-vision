package com.example.demo.controller;

import com.example.demo.common.InMemoryStore;
import com.example.demo.model.NotificationModels.BroadcastRequest;
import com.example.demo.model.NotificationModels.Channel;
import com.example.demo.model.NotificationModels.Notification;
import com.example.demo.model.NotificationModels.NotificationRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/notifications")
@Tag(name = "Notifications", description = "Messages sent to users")
public class NotificationController {

    private final InMemoryStore<Notification> store = new InMemoryStore<>("Notification");

    public NotificationController() {
        add(1, Channel.EMAIL, "Welcome", "Thanks for joining");
        add(2, Channel.PUSH, "Order shipped", "Your order is on the way");
    }

    private Notification add(long userId, Channel channel, String title, String message) {
        return store.create(id -> new Notification(id, userId, channel, title, message, false, Instant.now()));
    }

    private Notification markRead(Notification n) {
        return store.replace(n.id(), new Notification(n.id(), n.userId(), n.channel(), n.title(), n.message(), true, n.sentAt()));
    }

    @GetMapping
    @Operation(summary = "List notifications")
    public List<Notification> list(@RequestParam(required = false) Channel channel) {
        return store.all().stream().filter(n -> channel == null || n.channel() == channel).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a notification by id")
    public Notification get(@PathVariable long id) {
        return store.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send a notification")
    public Notification send(@Valid @RequestBody NotificationRequest r) {
        return add(r.userId(), r.channel(), r.title(), r.message());
    }

    @PostMapping("/broadcast")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Send to many users")
    public List<Notification> broadcast(@Valid @RequestBody BroadcastRequest r) {
        return r.userIds().stream().map(userId -> add(userId, r.channel(), r.title(), r.message())).toList();
    }

    @GetMapping("/user/{userId}")
    @Operation(summary = "Notifications for a user")
    public List<Notification> forUser(@PathVariable long userId) {
        return store.all().stream().filter(n -> n.userId() == userId).toList();
    }

    @GetMapping("/user/{userId}/unread-count")
    @Operation(summary = "Unread count for a user")
    public Map<String, Long> unreadCount(@PathVariable long userId) {
        return Map.of("unread", store.all().stream().filter(n -> n.userId() == userId && !n.read()).count());
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Mark as read")
    public Notification read(@PathVariable long id) {
        return markRead(store.get(id));
    }

    @PostMapping("/user/{userId}/read-all")
    @Operation(summary = "Mark all of a user's notifications as read")
    public List<Notification> readAll(@PathVariable long userId) {
        return forUser(userId).stream().map(this::markRead).toList();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a notification")
    public void delete(@PathVariable long id) {
        store.delete(id);
    }

    @GetMapping("/channels")
    @Operation(summary = "Available channels")
    public List<Channel> channels() {
        return Arrays.asList(Channel.values());
    }
}
