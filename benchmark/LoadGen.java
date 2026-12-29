import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

/**
 * A small closed-loop load generator, so the benchmark needs nothing but the JDK.
 * Usage: java LoadGen.java app baseUrl threads warmupSeconds measureSeconds [password]
 */
public class LoadGen {

    record Call(String method, String path, String type, String body) {
    }

    static Call get(String path) {
        return new Call("GET", path, null, null);
    }

    static Call json(String method, String path, String body) {
        return new Call(method, path, "application/json", body);
    }

    static Call graphql(String query) {
        return json("POST", "/graphql", "{\"query\":\"" + query.replace("\"", "\\\"") + "\"}");
    }

    static Call soap(String payload) {
        return new Call("POST", "/services", "text/xml; charset=utf-8",
                "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" xmlns:c=\"http://example.com/changes\">"
                        + "<s:Body>" + payload + "</s:Body></s:Envelope>");
    }

    /** Reads and updates of existing records, so memory does not grow while the load runs. */
    static Call[] mix(String app) {
        return switch (app) {
            case "shipment-manifestation" -> new Call[] {
                get("/api/shipments"), get("/api/shipments/1"), get("/api/manifests"),
                json("PUT", "/api/shipments/2/status", "{\"status\":\"IN_TRANSIT\"}") };
            case "order-processor" -> new Call[] {
                get("/api/orders"), get("/api/orders/1"), get("/api/orders/2"),
                json("POST", "/api/orders/3/process", null) };
            case "event-file-exporter" -> new Call[] {
                graphql("{ events { id name } }"), graphql("{ event(id: 1) { payload } }"),
                graphql("{ exports { id format status } }"), graphql("{ formats }") };
            case "zip-operator-export" -> new Call[] {
                graphql("{ archives { id name entryCount } }"), graphql("{ archive(id: 1) { name sizeBytes } }"),
                graphql("{ entries(archiveId: 1) { name sizeBytes } }"), graphql("{ stats { archives entries } }") };
            case "omni-change-bruzer" -> new Call[] {
                soap("<c:GetChangeRequest><c:id>1</c:id></c:GetChangeRequest>"),
                soap("<c:ListChangesRequest><c:system>billing</c:system></c:ListChangesRequest>"),
                soap("<c:ApproveChangeRequest><c:id>2</c:id></c:ApproveChangeRequest>") };
            default -> throw new IllegalArgumentException(app);
        };
    }

    static final class Session {
        final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .cookieHandler(new CookieManager()).build();
        final String base;
        String header;
        String token;

        Session(String base) {
            this.base = base;
        }

        HttpResponse<String> send(Call call) throws Exception {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + call.path()))
                    .method(call.method(), call.body() == null ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofString(call.body()));
            if (call.type() != null) {
                request.header("Content-Type", call.type());
            }
            if (token != null) {
                request.header(header, token);
            }
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }

        void csrf() throws Exception {
            String body = send(get("/auth/csrf")).body();
            header = field(body, "header");
            token = field(body, "token");
        }

        void logIn(String password) throws Exception {
            csrf();
            send(new Call("POST", "/login", "application/x-www-form-urlencoded",
                    "username=admin&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8)));
            csrf();
        }

        static String field(String json, String name) {
            var matcher = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
            return matcher.find() ? matcher.group(1) : null;
        }
    }

    public static void main(String[] args) throws Exception {
        String app = args[0];
        String base = args[1];
        int threads = Integer.parseInt(args[2]);
        long warmup = Long.parseLong(args[3]);
        long measure = Long.parseLong(args[4]);
        String password = args.length > 5 ? args[5] : null;
        Call[] calls = mix(app);

        Session[] sessions = new Session[threads];
        for (int i = 0; i < threads; i++) {
            sessions[i] = new Session(base);
            if (password != null) {
                sessions[i].logIn(password);
            }
        }

        long start = System.nanoTime() + warmup * 1_000_000_000L;
        long end = start + measure * 1_000_000_000L;
        long[][] latencies = new long[threads][];
        int[] counts = new int[threads];
        int[] errors = new int[threads];
        Thread[] workers = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            int me = i;
            latencies[i] = new long[4_000_000 / threads];
            workers[i] = Thread.ofPlatform().start(() -> {
                for (int n = me; System.nanoTime() < end; n++) {
                    long sent = System.nanoTime();
                    boolean ok;
                    try {
                        HttpResponse<String> answer = sessions[me].send(calls[n % calls.length]);
                        ok = answer.statusCode() / 100 == 2 && !answer.body().contains("\"errors\"");
                    } catch (Exception error) {
                        ok = false;
                    }
                    long done = System.nanoTime();
                    if (sent >= start && done <= end) {
                        if (!ok) {
                            errors[me]++;
                        } else if (counts[me] < latencies[me].length) {
                            latencies[me][counts[me]++] = done - sent;
                        }
                    }
                }
            });
        }
        for (Thread worker : workers) {
            worker.join();
        }

        long[] all = new long[Arrays.stream(counts).sum()];
        for (int i = 0, at = 0; i < threads; i++) {
            System.arraycopy(latencies[i], 0, all, at, counts[i]);
            at += counts[i];
        }
        Arrays.sort(all);
        System.out.printf("{\"requests\":%d,\"errors\":%d,\"rps\":%.1f,\"p50\":%.3f,\"p95\":%.3f,\"p99\":%.3f}%n",
                all.length, Arrays.stream(errors).sum(), all.length / (double) measure,
                percentile(all, 50), percentile(all, 95), percentile(all, 99));
    }

    static double percentile(long[] sorted, int p) {
        return sorted.length == 0 ? 0 : sorted[Math.min(sorted.length - 1, sorted.length * p / 100)] / 1e6;
    }
}
