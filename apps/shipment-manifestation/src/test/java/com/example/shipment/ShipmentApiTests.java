package com.example.shipment;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ShipmentApiTests {

    @LocalServerPort
    int port;

    private static final String BODY = "{\"origin\":\"Pune\",\"destination\":\"Dubai\",\"weightKg\":4.5}";

    @Test
    void fourGets() throws Exception {
        Client client = new Client(port);
        assertThat(client.get("/api/shipments").statusCode()).isEqualTo(200);
        assertThat(client.get("/api/shipments/1").body()).contains("Chennai");
        assertThat(client.get("/api/manifests").body()).contains("BlueDart");
        assertThat(client.get("/api/manifests/21").statusCode()).isEqualTo(200);
        assertThat(client.get("/api/shipments/9999").statusCode()).isEqualTo(404);
    }

    @Test
    void threePostsTwoPutsOneDelete() throws Exception {
        Client client = new Client(port);
        var created = client.json("POST", "/api/shipments", BODY);
        assertThat(created.statusCode()).isEqualTo(201);
        String id = Client.value(created.body(), "id");
        assertThat(client.json("POST", "/api/manifests",
                "{\"carrier\":\"DHL\",\"shipmentIds\":[" + id + "]}").statusCode()).isEqualTo(201);
        assertThat(client.json("POST", "/api/shipments/" + id + "/dispatch", null).body()).contains("DISPATCHED");
        assertThat(client.json("PUT", "/api/shipments/" + id, BODY.replace("Pune", "Goa")).body()).contains("Goa");
        assertThat(client.json("PUT", "/api/shipments/" + id + "/status", "{\"status\":\"DELIVERED\"}").body())
                .contains("DELIVERED");
        assertThat(client.send("DELETE", "/api/shipments/" + id, null, null).statusCode()).isEqualTo(204);
        assertThat(client.get("/api/shipments/" + id).statusCode()).isEqualTo(404);
    }

    @Test
    void rejectsBadInput() throws Exception {
        Client client = new Client(port);
        assertThat(client.json("POST", "/api/shipments", "{\"origin\":\"\",\"weightKg\":-1}").statusCode())
                .isEqualTo(400);
        assertThat(client.json("POST", "/api/manifests",
                "{\"carrier\":\"DHL\",\"shipmentIds\":[424242]}").statusCode()).isEqualTo(400);
    }
}
