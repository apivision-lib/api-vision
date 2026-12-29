package com.example.demo.controller;

import com.example.demo.model.OrderModels.Order;
import com.example.demo.model.OrderModels.OrderStatus;
import com.example.demo.model.UserModels.Role;
import com.example.demo.model.UserModels.User;
import com.example.demo.model.UserModels.UserRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.MutationMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.graphql.data.method.annotation.SubscriptionMapping;
import org.springframework.stereotype.Controller;
import reactor.core.publisher.Flux;

/** GraphQL over the same in-memory data as the REST controllers. */
@Controller
public class GraphQlDemoController {

    private final UserController users;
    private final OrderController orders;

    public GraphQlDemoController(UserController users, OrderController orders) {
        this.users = users;
        this.orders = orders;
    }

    @QueryMapping
    public List<User> users(@Argument Role role) {
        return users.list(role, 0, 100);
    }

    @QueryMapping
    public User user(@Argument long id) {
        return users.get(id);
    }

    @QueryMapping
    public List<Order> orders(@Argument OrderStatus status) {
        return orders.list(status);
    }

    @SubscriptionMapping
    public Flux<Order> orderUpdates(@Argument OrderStatus status) {
        return Flux.interval(Duration.ofSeconds(1))
                .take(10)
                .flatMapIterable(tick -> orders.list(status).stream().skip(tick).limit(1).toList());
    }

    @SchemaMapping(typeName = "Order", field = "user")
    public User orderUser(Order order) {
        return users.list(null, 0, 100).stream().filter(u -> u.id() == order.userId()).findFirst().orElse(null);
    }

    @MutationMapping
    public User createUser(@Argument @Valid UserRequest input) {
        return users.create(input);
    }

    @MutationMapping
    public User changeUserRole(@Argument long id, @Argument Role role) {
        return users.changeRole(id, role);
    }
}
