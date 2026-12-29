package com.example.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DemoApiApplicationTests {

	@LocalServerPort
	private int port;

	@Test
	void answersGraphQlFromTheSameDataAsRest() throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/graphql"))
				.header("Content-Type", "application/json")
				.POST(HttpRequest.BodyPublishers.ofString("{\"query\":\"{ user(id: 1) { name createdAt } }\"}"))
				.build();

		String body = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString()).body();

		assertThat(body).contains("Asha Rao").doesNotContain("errors");
	}

	@Test
	void answersSoapAndDescribesItInAWsdl() throws Exception {
		HttpClient client = HttpClient.newHttpClient();
		String envelope = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>"
				+ "<GetUserRequest xmlns=\"http://example.com/demo/users\"><id>1</id></GetUserRequest>"
				+ "</s:Body></s:Envelope>";
		HttpRequest call = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/services"))
				.header("Content-Type", "text/xml; charset=utf-8")
				.POST(HttpRequest.BodyPublishers.ofString(envelope))
				.build();
		HttpRequest wsdl = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/services/users.wsdl")).build();

		assertThat(client.send(call, HttpResponse.BodyHandlers.ofString()).body()).contains("Asha Rao");
		assertThat(client.send(wsdl, HttpResponse.BodyHandlers.ofString()).body()).contains("GetUser");
	}

}
