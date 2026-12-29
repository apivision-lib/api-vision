<div align="center">

<img src="docs/logo.svg" alt="API Vision" width="640">

**One workspace for REST, GraphQL and SOAP in Spring Boot.**<br>
A lightweight alternative to Swagger UI that you add as a dependency.

![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5_|_4-6DB33F?logo=springboot&logoColor=white)
![Java](https://img.shields.io/badge/Java-17_|_25-ED8B00?logo=openjdk&logoColor=white)
![OpenAPI](https://img.shields.io/badge/OpenAPI-3-6BA539?logo=openapiinitiative&logoColor=white)
![License](https://img.shields.io/badge/License-Apache_2.0-2f5fc4)

[Why](#why-this-dependency) · [Quick start](#quick-start) · [Switching](#switching-from-swagger-ui) · [Benchmarks](#benchmarks) · [Features](#features)

</div>

![API Vision showing the operations of a Spring Boot app](docs/workspace.jpg)

## Why this dependency

| | Swagger UI | API Vision |
|---|:---:|:---:|
| REST from your OpenAPI document | ✅ | ✅ |
| GraphQL queries, mutations and subscriptions | — | ✅ |
| SOAP operations from your WSDL, with WS-Security | — | ✅ |
| Log in with your app's own Spring Security users, no extra config | — | ✅ |
| Ready-to-send requests, checks, timing breakdown, cURL | partly | ✅ |
| First-visit download (uncompressed) | 2,280 KB | **103 KB** |

Swagger UI is a good REST documentation page. API Vision is for teams whose Spring Boot app speaks more than REST,
or who want to work with their APIs and not only read about them.

## Quick start

API Vision is **not on Maven Central yet**, so install it into your local Maven repository first:

```bash
git clone https://github.com/sanjay-s-far/api-vision.git
cd api-vision
./gradlew :apivision:publishToMavenLocal :apivision-boot3:publishToMavenLocal
```

The build needs JDK 25 or newer. Then add the one that matches your app:

| Your application | Artifact | Java |
|---|---|---|
| Spring Boot 4 | `apivision` | 25+ |
| Spring Boot 3.5 | `apivision-boot3` | 17+ |

**Gradle**

```groovy
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation 'io.github.sanjay-s-far:apivision:0.1.0-SNAPSHOT'          // Spring Boot 4
    // implementation 'io.github.sanjay-s-far:apivision-boot3:0.1.0-SNAPSHOT' // Spring Boot 3
}
```

**Maven**

```xml
<dependency>
    <groupId>io.github.sanjay-s-far</groupId>
    <artifactId>apivision</artifactId> <!-- apivision-boot3 for Spring Boot 3 -->
    <version>0.1.0-SNAPSHOT</version>
</dependency>
```

Start your app and open **http://localhost:8080/apivision**.

## Switching from Swagger UI

1. Remove `springdoc-openapi-starter-webmvc-ui`.
2. Add API Vision.

Your controllers, annotations and `/v3/api-docs` stay as they are, because the same springdoc generator builds the
document.

**Check these before you switch**

| What changes | What to do |
|---|---|
| The page moves from `/swagger-ui` to `/apivision` | Update bookmarks, proxy and security rules |
| With Spring Security and a `UserDetailsService`, `/v3/api-docs` **asks for a log in** | Tools can use HTTP Basic, or set `apivision.login.enabled=false` |
| `springdoc.swagger-ui.*` settings and Swagger UI plugins no longer apply | Use the `apivision.*` settings |
| No built-in OAuth2 sign-in flow | Paste a token, or keep Swagger UI if you rely on the flow |
| One OpenAPI document at a time, no group selector | Set `apivision.spec-url` to the group you want |
| Fonts load from Google Fonts | System fonts are used when offline |

Spring MVC only: WebFlux applications are not supported.

## Benchmarks

Five apps (REST, GraphQL, SOAP), each built with no docs UI, with Swagger UI and with API Vision, on Spring Boot 4.

| Compared with no docs UI | Swagger UI | API Vision |
|---|---|---|
| Extra startup time | 0.10 to 0.19 s | 0.08 to 0.16 s |
| Extra resident memory, idle | 20 to 61 MB | 5 to 59 MB |
| Extra heap, idle | 1.8 to 3.1 MB | 1.2 to 2.4 MB |
| Extra jar size | 3.9 to 5.5 MB | 2.6 to 4.2 MB |
| Throughput and latency | no difference beyond noise | no difference beyond noise |

**What this means:** adding API Vision did not measurably slow the APIs down, and it costs about the same as
Swagger UI or a little less. It is not a speed upgrade.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/docs-bytes-dark.svg">
  <img alt="Downloaded on a first visit to the docs (KB)" src="benchmark/charts/docs-bytes.svg">
</picture>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="benchmark/charts/jar-size-dark.svg">
  <img alt="Application jar size (MB)" src="benchmark/charts/jar-size.svg">
</picture>

Measured on one laptop (Apple M5) with the load generator on the same machine, so read these as comparisons, not
capacity figures. All charts, raw data and the method: **[BENCHMARK.md](BENCHMARK.md)**.

## Features

### GraphQL

Queries, mutations and subscriptions from your Spring for GraphQL schema, each with a ready document. Query and
variables sit side by side. Subscriptions use server-sent events: press **Subscribe** to watch and **Stop** to end.

- Introspection must stay enabled (`spring.graphql.schema.introspection.enabled`).
- WebSocket-only subscriptions are not supported.

### SOAP

Operations from your Spring Web Services WSDL, each with a ready envelope, formatted responses and flagged faults.
WS-Security UsernameToken (plain or digest, optional timestamp) is added when you send.

- Reads WSDL 1.1 document/literal with the schema inside the WSDL.
- Imported schemas, attributes, X.509 signatures and encryption are not supported.

### Protected APIs

If the GraphQL schema or a WSDL needs authorization, the side panel asks for a bearer token or `user:password`.
Credentials are kept in that browser tab only.

### Log in

There is no log in unless your app has security. When it uses Spring Security with a `UserDetailsService`, the
workspace and the OpenAPI document ask for one of those users. Your rules for your own APIs stay as they are.

### Request tabs

Tabs follow the OpenAPI document: Params, Body and Authorization are disabled when an endpoint has none. The body
editor handles JSON, text, XML, form fields, multipart and files. Declare security with `@SecurityRequirement` to
show it up front.

## Configuration

| Property | Default |
|---|---|
| `apivision.enabled` | `true` |
| `apivision.path` | `/apivision` |
| `apivision.spec-url` | `/v3/api-docs` |
| `apivision.login.enabled` | `true` |

## Try the demo

```bash
./gradlew :apps:demo-api:bootRun
```

Open http://localhost:8080/apivision for REST, GraphQL and SOAP examples. Add `-PwithSecurity` to see the log in;
the user is `user` and the password is printed at startup.

## Project layout

```
apivision/          the library
apivision-boot3/    the same sources built for Spring Boot 3
apps/               demo app and the five benchmark apps
benchmark/          scripts, raw results and charts
```

The benchmark apps build with Gradle and Maven; `docs` picks `none`, `swagger` or `apivision`:

```bash
./gradlew :apps:shipment-manifestation:bootRun -Pdocs=apivision
```

```bash
./gradlew :apivision:publish && cd apps && mvn verify -Ddocs=apivision
```

For the two secured apps set `APP_PASSWORD` (12 characters or more); the user is `admin`. Set `COOKIE_SECURE=false`
to use command-line tools over plain HTTP.

## Tests

```bash
./gradlew test
```

The Spring Boot 3 build is tested on 3.5.16. Its tests have been run on Java 27, not yet on Java 17.

## License

[Apache 2.0](LICENSE)
