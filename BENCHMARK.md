# Benchmark: no docs UI, Swagger UI and API Vision

Five Spring Boot apps, each built three ways: with no API docs UI, with Swagger UI
(`springdoc-openapi-starter-webmvc-ui` 3.3.1) and with API Vision. The same code and settings otherwise.
A visual version of this report is in [benchmark/report.html](benchmark/report.html).

## Result in short

| | Swagger UI | API Vision |
|---|---|---|
| Extra startup time over no docs UI | 0.10 to 0.19 s | 0.08 to 0.16 s |
| Extra resident memory when idle | 20 to 61 MB | 5 to 59 MB |
| Extra heap when idle | 1.8 to 3.1 MB | 1.2 to 2.4 MB |
| Extra jar size | 3.9 to 5.5 MB | 2.6 to 4.2 MB |
| Downloaded on a first visit (uncompressed) | about 2,280 KB | about 103 KB |
| Effect on throughput and latency | none that stands out from the noise | none that stands out from the noise |
| Shows GraphQL and SOAP operations | no | yes |

- **On the server the two are close.** Both generate the API description with springdoc, and most of what a
  docs UI costs at startup and in memory is the same for both.
- **API Vision is clearly lighter to deliver:** a jar about 1.3 MB smaller and about 22 times fewer bytes for the browser.
- **In the browser** (measured before subscriptions and WS-Security were added) the page loaded sooner (58 ms against 99 ms) with fewer elements, but the JavaScript heap was
  about the same (18.6 MB against 17.7 MB). This is one visit each, so read it as an indication.
- **For GraphQL and SOAP, Swagger UI is only overhead.** It shows "No operations defined in spec".
- **API Vision loads its fonts from Google Fonts**, which Swagger UI does not. Those bytes are not in the figures
  above, and it falls back to system fonts offline.

## The applications

| Application | Protocol | Operations | Log in |
|---|---|---|---|
| shipment-manifestation | REST | 10: 4 GET, 3 POST, 2 PUT, 1 DELETE | no |
| order-processor | REST | 5: 2 GET, 2 POST, 1 DELETE | yes |
| event-file-exporter | GraphQL | 5 queries, 5 mutations | yes |
| zip-operator-export | GraphQL | 5 queries, 3 mutations | no |
| omni-change-bruzer | SOAP | 5 | no |

All five build with Gradle and with Maven, and their integration tests (20 in all) call every operation over HTTP.

### The log in

On unless `app.security.enabled=false` in `application.properties`. Sessions with CSRF protection, BCrypt
(strength 12), no password in the source, a 15 minute lock after 5 wrong passwords per user and address,
`HttpOnly`, `SameSite=Strict` and `Secure` cookies, and protective response headers. It is one account held in
memory, so a real deployment would still need a user store, HTTPS and a second factor.

### How the SOAP service is tested

Real envelopes are posted to `/services`: all five operations, the WSDL, a fault for a missing record, a request
that breaks the XML schema, and a request with a DOCTYPE (which must be refused).

## Startup time

<!-- startup -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/startup-dark.svg">
  <img alt="Startup time until the first response (s)" src="benchmark/charts/startup.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 0.79 | 0.89 | 0.91 |
| order-processor | 1.15 | 1.25 | 1.23 |
| event-file-exporter | 1.30 | 1.44 | 1.42 |
| zip-operator-export | 0.91 | 1.10 | 1.07 |
| omni-change-bruzer | 0.86 | 1.04 | 1.01 |
<!-- /startup -->

## Memory

<!-- memory-idle -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/memory-idle-dark.svg">
  <img alt="Memory after start, idle (resident MB)" src="benchmark/charts/memory-idle.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 205 | 225 | 215 |
| order-processor | 212 | 242 | 238 |
| event-file-exporter | 241 | 277 | 246 |
| zip-operator-export | 198 | 259 | 248 |
| omni-change-bruzer | 186 | 241 | 245 |
<!-- /memory-idle -->

<!-- memory-docs -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/memory-docs-dark.svg">
  <img alt="Heap in use after one visit to the docs (MB)" src="benchmark/charts/memory-docs.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 12.8 | 16.2 | 15.8 |
| order-processor | 13.7 | 17.5 | 17.2 |
| event-file-exporter | 14.6 | 17.9 | 17.6 |
| zip-operator-export | 13.1 | 16.6 | 16.3 |
| omni-change-bruzer | 13.0 | 16.6 | 16.2 |
<!-- /memory-docs -->

<!-- memory-peak -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/memory-peak-dark.svg">
  <img alt="Peak memory under load (resident MB)" src="benchmark/charts/memory-peak.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 284 | 286 | 265 |
| order-processor | 279 | 333 | 310 |
| event-file-exporter | 358 | 357 | 356 |
| zip-operator-export | 362 | 397 | 363 |
| omni-change-bruzer | 377 | 383 | 407 |
<!-- /memory-peak -->

Peak memory moves with when the garbage collector happens to run, so single differences here mean little.

<!-- metaspace -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/metaspace-dark.svg">
  <img alt="Class metadata after load (Metaspace MB)" src="benchmark/charts/metaspace.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 37.2 | 42.4 | 42.3 |
| order-processor | 38.5 | 44.3 | 44.4 |
| event-file-exporter | 46.9 | 54.2 | 53.9 |
| zip-operator-export | 43.9 | 51.1 | 50.8 |
| omni-change-bruzer | 39.8 | 48.0 | 47.9 |
<!-- /metaspace -->

## Performance

<!-- throughput -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/throughput-dark.svg">
  <img alt="Throughput under load (requests per second)" src="benchmark/charts/throughput.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 42,670 | 44,685 | 43,120 |
| order-processor | 40,191 | 38,770 | 41,198 |
| event-file-exporter | 30,676 | 31,173 | 29,839 |
| zip-operator-export | 30,358 | 30,630 | 30,418 |
| omni-change-bruzer | 16,821 | 17,281 | 17,432 |
<!-- /throughput -->

<!-- latency -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/latency-dark.svg">
  <img alt="95th percentile latency under load (ms)" src="benchmark/charts/latency.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 0.63 | 0.61 | 0.63 |
| order-processor | 0.65 | 0.65 | 0.62 |
| event-file-exporter | 0.93 | 0.93 | 0.97 |
| zip-operator-export | 0.92 | 0.94 | 0.93 |
| omni-change-bruzer | 2.18 | 2.03 | 2.05 |
<!-- /latency -->

Compare the three variants of one app, not one app with another: each app has its own mix of requests.
The runs of a single variant differ from each other by more than the variants do (see the thin lines in the charts).

## Disk and JRE space

<!-- jar-size -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/jar-size-dark.svg">
  <img alt="Application jar size (MB)" src="benchmark/charts/jar-size.svg">
</picture>

| Application | No docs UI | Swagger UI | API Vision |
|---|---:|---:|---:|
| shipment-manifestation | 22.0 | 25.9 | 24.6 |
| order-processor | 26.0 | 29.9 | 28.6 |
| event-file-exporter | 31.1 | 36.6 | 35.3 |
| zip-operator-export | 27.1 | 32.6 | 31.3 |
| omni-change-bruzer | 23.4 | 28.8 | 27.5 |
<!-- /jar-size -->

The smallest Java runtime `jlink` can build for these apps is **54 MB for every variant** (54.3 MB for the SOAP
app). The docs UI does not change which JDK modules are needed; only the jar grows. Each app was started once on
its trimmed runtime to check it works.

## The cost of opening the docs

<!-- docs-bytes -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/docs-bytes-dark.svg">
  <img alt="Downloaded on a first visit to the docs (KB)" src="benchmark/charts/docs-bytes.svg">
</picture>

| Application | Swagger UI | API Vision |
|---|---:|---:|
| shipment-manifestation | 2,286 | 106 |
| order-processor | 2,283 | 104 |
| event-file-exporter | 2,282 | 102 |
| zip-operator-export | 2,282 | 102 |
| omni-change-bruzer | 2,282 | 102 |
<!-- /docs-bytes -->

<!-- docs-spec -->
<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/docs-spec-dark.svg">
  <img alt="First build of the API description (ms)" src="benchmark/charts/docs-spec.svg">
</picture>

| Application | Swagger UI | API Vision |
|---|---:|---:|
| shipment-manifestation | 82 | 88 |
| order-processor | 78 | 86 |
| event-file-exporter | 26 | 31 |
| zip-operator-export | 27 | 35 |
| omni-change-bruzer | 26 | 30 |
<!-- /docs-spec -->

For the GraphQL and SOAP apps the API description is empty. API Vision reads the GraphQL schema and the WSDL
separately; those requests are not included here.

## Screens

| Swagger UI, REST | API Vision, REST |
|---|---|
| ![Swagger UI listing the shipment endpoints](benchmark/screenshots/swagger-rest.jpg) | ![API Vision listing the shipment endpoints](benchmark/screenshots/apivision-rest.jpg) |

| Swagger UI, GraphQL app | API Vision, GraphQL app |
|---|---|
| ![Swagger UI saying no operations are defined](benchmark/screenshots/swagger-graphql.jpg) | ![API Vision with query and variables side by side](benchmark/screenshots/apivision-graphql.jpg) |

## How it was measured

- **Machine:** Apple M5, 10 cores, 16 GB, macOS 27.3.1, Java 27.0.1.1, apps compiled for Java 25, Spring Boot 4.2.1.
- **JVM:** `-Xmx512m -XX:+UseG1GC`.
- **Startup:** 7 fresh JVMs per variant, timed from launch to the first HTTP response. Variants took turns in shuffled order.
- **Memory:** resident size from `ps`; heap and Metaspace from `jcmd` after a forced full GC.
- **Load:** 16 concurrent clients, 10 s warm-up, 15 s measured, 3 runs per variant. Reads and updates of
  existing records only. No request failed.
- **Limits:** a laptop that was not otherwise idle, with the load generator on the same machine as the server and
  data held in memory. The figures compare the variants; they are not capacity numbers for a server.
- Raw data: [results.json](benchmark/results/results.json), [browser.json](benchmark/results/browser.json).

## Run it again

```bash
benchmark/build-jars.sh
```

```bash
python3 benchmark/measure.py
```

```bash
python3 benchmark/report.py
```

The second takes about half an hour. The summary tables and the text around the charts are written by hand,
so check them against new numbers.
