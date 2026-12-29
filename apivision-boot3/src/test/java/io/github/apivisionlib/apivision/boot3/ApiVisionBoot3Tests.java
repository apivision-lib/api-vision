package io.github.apivisionlib.apivision.boot3;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.ws.wsdl.WsdlDefinition;
import org.springframework.ws.wsdl.wsdl11.SimpleWsdl11Definition;

/** A Spring Boot 3 application with GraphQL, SOAP and Spring Security, called over HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.security.user.name=tester", "spring.security.user.password=test-only"})
class ApiVisionBoot3Tests {

    @SpringBootApplication
    static class TestApp {

        @Bean
        WsdlDefinition orders() {
            return new SimpleWsdl11Definition(new ByteArrayResource("<definitions/>".getBytes()));
        }
    }

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path, boolean signedIn) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Accept", "application/json");
        if (signedIn) {
            request.header("Authorization", "Basic dGVzdGVyOnRlc3Qtb25seQ==");
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void runsOnSpringBoot3() {
        assertThat(SpringBootVersion.getVersion()).startsWith("3.");
    }

    @Test
    void asksToLogInAndKeepsTheApplicationsProtection() throws Exception {
        assertThat(get("/v3/api-docs", false).statusCode()).isEqualTo(401);
        assertThat(get("/apivision/config.json", false).statusCode()).isEqualTo(401);
        assertThat(get("/api/anything", false).statusCode()).isEqualTo(401);
        assertThat(get("/apivision/login.html", false).statusCode()).isEqualTo(200);
    }

    @Test
    void servesTheWorkspaceWithGraphQlAndSoap() throws Exception {
        assertThat(get("/v3/api-docs", true).body()).contains("\"openapi\"");
        assertThat(get("/apivision/app.js", true).statusCode()).isEqualTo(200);
        assertThat(get("/apivision/config.json", true).body())
                .contains("\"graphqlPath\":\"/graphql\"", "/services/orders.wsdl", "\"login\":true");
    }
}
