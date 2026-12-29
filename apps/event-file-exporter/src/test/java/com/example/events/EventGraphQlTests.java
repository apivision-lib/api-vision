package com.example.events;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.security.password=test-only-password-123", "server.servlet.session.cookie.secure=false"})
class EventGraphQlTests {

    private static final String PASSWORD = "test-only-password-123";

    @LocalServerPort
    int port;

    private static String call(Client client, String query) throws Exception {
        var answer = client.json("POST", "/graphql", "{\"query\":\"" + query.replace("\"", "\\\"") + "\"}");
        assertThat(answer.statusCode()).isEqualTo(200);
        assertThat(answer.body()).doesNotContain("\"errors\"");
        return answer.body();
    }

    private Client loggedIn() throws Exception {
        Client client = new Client(port);
        assertThat(client.logIn("admin", PASSWORD)).isEqualTo(200);
        return client;
    }

    @Test
    void fiveQueries() throws Exception {
        Client client = loggedIn();
        assertThat(call(client, "{ events { id name } }")).contains("event-1");
        assertThat(call(client, "{ event(id: 1) { payload } }")).contains("payload 1");
        assertThat(call(client, "{ exports { id format } }")).contains("CSV");
        assertThat(call(client, "{ export(id: 21) { status content } }")).contains("READY");
        assertThat(call(client, "{ formats }")).contains("JSON");
    }

    @Test
    void fiveMutations() throws Exception {
        Client client = loggedIn();
        String event = Client.value(call(client, "mutation { createEvent(name: \"=cmd\", payload: \"x\") { id } }"), "id");
        String export = call(client,
                "mutation { createExport(eventIds: [" + event + "], format: \"CSV\") { id content } }");
        assertThat(export).contains("'=cmd");
        String id = Client.value(export, "id");
        assertThat(call(client, "mutation { cancelExport(id: " + id + ") { status } }")).contains("CANCELLED");
        assertThat(call(client, "mutation { deleteExport(id: " + id + ") }")).contains("true");
        assertThat(call(client, "mutation { deleteEvent(id: " + event + ") }")).contains("true");
    }

    @Test
    void needsLogIn() throws Exception {
        Client client = new Client(port);
        client.csrf();
        assertThat(client.json("POST", "/graphql", "{\"query\":\"{ formats }\"}").statusCode()).isEqualTo(401);
    }
}
