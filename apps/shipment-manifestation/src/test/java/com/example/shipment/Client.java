package com.example.shipment;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** A browser-like client: keeps cookies and sends the CSRF token once it has one. */
class Client {

    private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    private final String base;
    private String header;
    private String token;

    Client(int port) {
        this.base = "http://localhost:" + port;
    }

    HttpResponse<String> send(String method, String path, String type, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (type != null) {
            request.header("Content-Type", type);
        }
        if (token != null) {
            request.header(header, token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, null, null);
    }

    HttpResponse<String> json(String method, String path, String body) throws Exception {
        return send(method, path, "application/json", body);
    }

    void csrf() throws Exception {
        String body = get("/auth/csrf").body();
        header = value(body, "header");
        token = value(body, "token");
    }

    int logIn(String name, String password) throws Exception {
        csrf();
        HttpResponse<String> answer = send("POST", "/login", "application/x-www-form-urlencoded",
                "username=" + name + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8));
        boolean ok = answer.statusCode() == 302 && !answer.headers().firstValue("location").orElse("").contains("error");
        csrf();
        return ok ? 200 : 401;
    }

    static String value(String json, String field) {
        var matcher = Pattern.compile("\"" + field + "\":\"?([^\",}\\]]+)").matcher(json);
        return matcher.find() ? matcher.group(1) : null;
    }
}
