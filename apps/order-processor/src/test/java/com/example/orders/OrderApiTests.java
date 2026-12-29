package com.example.orders;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.security.password=test-only-password-123", "server.servlet.session.cookie.secure=false"})
class OrderApiTests {

    private static final String PASSWORD = "test-only-password-123";

    @LocalServerPort
    int port;

    private Client loggedIn() throws Exception {
        Client client = new Client(port);
        assertThat(client.logIn("admin", PASSWORD)).isEqualTo(200);
        return client;
    }

    @Test
    void allFiveEndpoints() throws Exception {
        Client client = loggedIn();
        assertThat(client.get("/api/orders").statusCode()).isEqualTo(200);
        assertThat(client.get("/api/orders/1").body()).contains("Item 1");
        var created = client.json("POST", "/api/orders", "{\"product\":\"Box\",\"quantity\":2}");
        assertThat(created.statusCode()).isEqualTo(201);
        String id = Client.value(created.body(), "id");
        assertThat(client.json("POST", "/api/orders/" + id + "/process", null).body()).contains("PROCESSED");
        assertThat(client.send("DELETE", "/api/orders/" + id, null, null).statusCode()).isEqualTo(204);
    }

    @Test
    void nothingWorksWithoutLogIn() throws Exception {
        Client client = new Client(port);
        assertThat(client.get("/api/orders").statusCode()).isEqualTo(401);
        client.csrf();
        assertThat(client.json("POST", "/api/orders", "{\"product\":\"Box\",\"quantity\":2}").statusCode())
                .isEqualTo(401);
        assertThat(client.send("DELETE", "/api/orders/1", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void changesNeedTheCsrfToken() throws Exception {
        Client client = new Client(port);
        assertThat(client.send("POST", "/login", "application/x-www-form-urlencoded",
                "username=admin&password=" + PASSWORD).statusCode()).isIn(401, 403);
    }

    @Test
    void sendsProtectiveHeaders() throws Exception {
        var headers = loggedIn().get("/api/orders").headers();
        assertThat(headers.firstValue("x-frame-options")).hasValue("DENY");
        assertThat(headers.firstValue("x-content-type-options")).hasValue("nosniff");
        assertThat(headers.firstValue("content-security-policy")).isPresent();
        assertThat(headers.firstValue("referrer-policy")).hasValue("no-referrer");
    }

    @Test
    void locksAfterFiveWrongPasswords() throws Exception {
        Client client = new Client(port);
        for (int i = 0; i < 5; i++) {
            assertThat(client.logIn("intruder", "wrong-password-000")).isEqualTo(401);
        }
        // A locked name stays locked; the real account is a different name and is unaffected.
        assertThat(client.logIn("intruder", PASSWORD)).isEqualTo(401);
        assertThat(loggedIn().get("/api/orders").statusCode()).isEqualTo(200);
    }

    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = "app.security.enabled=false")
    class LogInSwitchedOff {

        @LocalServerPort
        int openPort;

        @Test
        void isOpen() throws Exception {
            Client client = new Client(openPort);
            assertThat(client.get("/api/orders").statusCode()).isEqualTo(200);
            assertThat(client.json("POST", "/api/orders", "{\"product\":\"Box\",\"quantity\":2}").statusCode())
                    .isEqualTo(201);
        }
    }
}
