# Inventory Management System

A Java 17 and Spring Boot backend for managing products, tracking stock and placing orders. Spring Cloud Gateway is the client entry point. It validates Keycloak access tokens, checks permissions and routes requests to services registered with Eureka.

[Architecture](#system-architecture) · [Routes and roles](#gateway-routes) · [Run locally](#getting-started) · [Test an order](#test-an-order) · [Monitor the gateway](#gateway-monitoring) · [Roadmap](docs/ROADMAP.md)

## Project Overview

The project separates business responsibilities into three independently running services. Product manages the catalogue and sale availability. Inventory tracks the quantity of each item and its associated product. Order checks both services before saving an order in MySQL.

The gateway gives clients a stable address even when Product and Inventory start on different ports. Inside the system, Order calls those services directly using a load-balanced WebClient. Apache Kafka carries order events to Inventory asynchronously.

Prometheus collects gateway metrics every 15 seconds using its own Keycloak service account. Grafana displays traffic, response times, HTTP errors and JVM resource usage in a ten-panel dashboard.

## System Architecture

The diagram shows where requests go, how the services find each other and how the gateway is monitored. Solid arrows show API calls, signing keys and events. Dashed lines show Eureka registration and discovery.

```mermaid
flowchart TB
    F["Grafana · 3000"] -->|PromQL| M["Prometheus · 9090"]
    C["Client / Postman"] -->|Sign in with PKCE| K["Keycloak · 8180"]
    M -->|Client credentials| K
    C -->|Bearer token| G["API Gateway + LoadBalancer · 8080"]
    M -->|GET /actuator/prometheus| G
    K -->|Public signing keys| G

    G -->|Order routes| O["Order + LoadBalancer · 9002"]
    G -->|Inventory routes| I["Inventory Service"]
    G -->|Product routes| P["Product · 1 or more instances"]
    O -->|Check stock| I
    O -->|Check sale availability| P
    O -->|Publish| B["Kafka · 9092"]
    B -->|order_event| I

    O --> OD[("MySQL · orders")]
    I --> IDB[("MySQL · inventory")]
    P --> PD[("MySQL · product")]

    G -.-> E["Eureka · 8761"]
    O -.-> E
    I -.-> E
    P -.-> E
    classDef default fill:#ffffff,stroke:#202020,color:#111111
```

- **Routing.** The gateway and Order each run Spring Cloud LoadBalancer. With two Product instances in Eureka, each call selects one instance. Both instances share the `product` database.
- **Authentication.** Keycloak issues tokens. Spring Security uses Keycloak’s public keys to verify signatures at the gateway. The gateway can reuse cached keys across requests.
- **Messaging.** Order starts publishing to Kafka before validating the request. Inventory currently logs events. A log entry alone cannot confirm a saved order.
- **Monitoring.** Grafana queries Prometheus. Prometheus scrapes the gateway directly. The dashboard shows the gateway’s view of HTTP requests and its own JVM metrics. Product, Inventory and Order have no individual scrape targets in this configuration.

## Microservices and Modules

| Module | Responsibility | Port |
| --- | --- | --- |
| `apiGateway` | Checks JWTs and roles, routes HTTP requests and exposes protected Actuator endpoints. | `8080` |
| `product` | Manages product information and sale availability across one or more instances. | Dynamic (`0`) |
| `inventory` | Manages stock quantities and receives order events from Kafka. | Dynamic (`0`) |
| `order` | Publishes order events, checks inventory and sale availability, and persists valid orders. | `9002` |
| `discoveryServer` | Maintains the Eureka registry of available service instances. | `8761` |
| `base` | Shared Java DTOs for inter-service event contracts, including `OrderEventDTO`. | Not applicable |

## Gateway Routes

Use `http://localhost:8080/api/v1` as the base URL. Each request needs a bearer access token. Having any one of the roles in the last column grants access to that route.

| Method | Path after `/api/v1` | Destination | Allowed realm roles |
| --- | --- | --- | --- |
| POST | `/createOrder` | `lb://order` | `CUSTOMER`, `STAFF`, `ADMIN` |
| GET | `/getOrders` | `lb://order` | `STAFF`, `ADMIN` |
| GET | `/getProducts` | `lb://product` | `CUSTOMER`, `STAFF`, `ADMIN` |
| GET | `/getProductByProductId/{productId}` | `lb://product` | `CUSTOMER`, `STAFF`, `ADMIN` |
| GET | `/getAllInventory` | `lb://inventory` | `STAFF`, `ADMIN` |
| GET | `/getItemById/{itemId}` | `lb://inventory` | `STAFF`, `ADMIN` |

The [gateway configuration](apiGateway/src/main/resources/application.properties) defines four routes for six endpoints. Each route matches a method and path. The `lb://` URI names the destination service. The two Order routes have distinct IDs, `order-service-post` and `order-service-get`. Product and Inventory each use one route for two GET paths.

For example, `GET /api/v1/getItemById/7` goes straight from the gateway to Inventory. A `POST /api/v1/createOrder` goes to Order, which then calls Inventory and Product itself.

### Gateway security

[SecurityConfig.java](apiGateway/src/main/java/com/apiGateway/apiGateway/config/SecurityConfig.java) configures the gateway as a stateless OAuth 2.0 resource server. It checks the JWT signature, expiry, issuer and audience. It maps Keycloak realm roles from `realm_access.roles` to Spring Security authorities such as `ROLE_STAFF`. Unmatched requests are denied.

The two Actuator endpoints use the gateway root URL, outside the `/api/v1` prefix.

| Method | Path | Allowed realm roles | Purpose |
| --- | --- | --- | --- |
| GET | `/actuator/health` | `ADMIN` | Overall gateway health |
| GET | `/actuator/prometheus` | `ADMIN`, `MONITORING` | Gateway metrics in Prometheus format |

A missing, expired or invalid token normally produces `401 Unauthorized`. A valid token with insufficient permissions produces `403 Forbidden`. For example, a service account with only `MONITORING` can read metrics and receives `403` on the health endpoint.

> **Security boundary.** The gateway enforces these rules. Direct connections to business service ports bypass the gateway. Keep those ports on a trusted development network until the services enforce their own access controls.

## Technologies Used

| Technology | Purpose |
| --- | --- |
| Java 17 | Backend programming language |
| Spring Boot | Microservice development and auto-configuration |
| Spring MVC / REST APIs | HTTP endpoints for business operations |
| Spring Cloud Gateway Server Web MVC | Path and method routing for client requests |
| Spring WebFlux WebClient | Synchronous request-response communication using WebClient with `.block()` |
| Spring Cloud Netflix Eureka | Service registration and discovery |
| Spring Cloud LoadBalancer | Instance selection for gateway routes and internal WebClient calls |
| Apache Kafka / Spring Kafka | Asynchronous producer-consumer messaging |
| MySQL | Relational persistence with a separate logical database per business service |
| Spring Data JPA / Hibernate | Object-relational mapping and repository-based persistence |
| Jackson JSON serialization | Conversion between Java event objects and JSON message bytes |
| ModelMapper / Lombok | DTO mapping and reduced Java boilerplate |
| Maven | Multi-module builds and dependency management |
| Docker | Local Kafka and Keycloak containers |
| Docker Compose | Prometheus and Grafana on a shared Docker network with persistent volumes |
| Keycloak / OpenID Connect / Spring Security | User and service authentication, JWT validation and role-based access control |
| Spring Boot Actuator / Micrometer | Gateway health and runtime measurements |
| Prometheus / Grafana | Time-series storage, PromQL queries and dashboard visualization |
| Postman | API testing and integration experiments |
| Git / GitHub | Version control |

## Core Engineering Concepts

- **Separation of concerns** keeps routing in the gateway and business logic in the three services.
- **Synchronous communication** lets Order wait for the stock and product details it needs to validate a request.
- **Asynchronous communication** lets Inventory consume Kafka events independently of the HTTP response.
- **Service discovery** uses Eureka registration, heartbeats and registry updates to track service instances.
- **Client-side load balancing** resolves a service name to an available instance for each request.
- **Horizontal scaling** lets multiple instances register under one service name on different ports.
- **Registry caching** lets clients use previously discovered addresses during a temporary Eureka outage, as long as those addresses remain valid.
- **Dependency injection and layered architecture** separate controllers, services, repositories, configuration and messaging components.
- **DTOs and serialization** let the producer and consumer exchange a shared event as JSON.
- **Database separation** gives each business service its own logical MySQL database.

## Order Processing Workflow

1. The client sends an authenticated `POST /api/v1/createOrder` to the gateway on port `8080`. The `lb://order` route forwards the request to an Order instance.
2. [OrderController](order/src/main/java/com/example/order/controller/OrderController.java) asks the Kafka producer to send an `OrderEventDTO` to `order_event` before calling `saveOrder`.
3. [OrderService](order/src/main/java/com/example/order/service/OrderService.java) calls Inventory with the requested `itemId`. Inventory returns the stock quantity and the associated `productId`.
4. Order uses that `productId` to ask a Product instance whether the product is for sale.
5. If stock is sufficient and the product is for sale, Order saves the order in MySQL. Otherwise, it returns an error message. The gateway passes the response back to the client.

> **Current Kafka behavior.** The [Inventory consumer](inventory/src/main/java/com/example/inventory/kafka/OrderConsumer.java) logs the event asynchronously. A rejected order can still produce a log entry because publication starts before validation. Check the saved orders to confirm success. Stock deduction is still pending.

## Service Discovery and Load Balancing

The gateway and all three business services register with Eureka and send heartbeats. The gateway and Order use locally cached registry entries to route requests directly to available instances.

```properties
eureka.client.service-url.defaultZone=http://localhost:8761/eureka
```

The Order Service configures a load-balanced builder in [OrderApplication](order/src/main/java/com/example/order/OrderApplication.java).

```java
@Bean
@LoadBalanced
public WebClient.Builder webClientBuilder() {
    return WebClient.builder();
}
```

Order calls Inventory and Product at these internal URLs.

```text
http://inventory/api/v1/getItemById/{itemId}
http://product/api/v1/getProductByProductId/{productId}
```

These URLs stay the same when a Product instance joins the registry or restarts on a different port.

## Kafka Event Communication

| Setting | Value |
| --- | --- |
| Broker | `localhost:9092` |
| Topic | `order_event` |
| Producer | Order Service (`KafkaTemplate`) |
| Consumer | Inventory Service (`@KafkaListener`) |
| Consumer group | `inventory` |
| Payload | Shared `OrderEventDTO` with `message` and `status` serialized as JSON |

The producer serializes each event as JSON. The consumer wraps the JSON deserializer in `ErrorHandlingDeserializer` and logs each received event.

## Repository Structure

| Location | Contents |
| --- | --- |
| [apiGateway/](apiGateway/) | Gateway routes, JWT validation, role checks and Actuator settings |
| [base/](base/) | Shared event DTOs |
| [discoveryServer/](discoveryServer/) | Eureka Server |
| [inventory/](inventory/) | Inventory API, persistence and Kafka consumer |
| [order/](order/) | Order API, WebClient and Kafka producer |
| [product/](product/) | Product API and persistence |
| [monitoring/](monitoring/) | Docker Compose, Prometheus scrape settings and Grafana provisioning |
| [docs/](docs/) | [Draft roadmap](docs/ROADMAP.md) and [roadmap PDF](docs/Inventory-System-Roadmap.pdf) |
| [pom.xml](pom.xml) | Parent Maven project and dependency management |
| [README.md](README.md) | Current architecture, setup and API examples |

## Getting Started

### Prerequisites

- JDK 17 and Maven
- MySQL on port `3306` with databases named `orders`, `inventory` and `product`
- Apache Kafka on `localhost:9092` with the `order_event` topic
- Keycloak on `http://localhost:8180`
- Docker Desktop with Docker Compose for local monitoring
- IntelliJ IDEA or another Java IDE, plus Postman for testing

### Build and run

```bash
git clone https://github.com/Raygit2024/inventory-management-system.git
cd inventory-management-system
```

1. Start MySQL, Kafka and Keycloak. If you already have the local containers, run `docker start kafka inventory-keycloak`. Wait for the [Keycloak console](http://localhost:8180/admin/) to respond.
2. Configure database credentials in each business service’s local run configuration using `SPRING_DATASOURCE_USERNAME` and `SPRING_DATASOURCE_PASSWORD`. Keep credentials out of source control.
3. Configure the Keycloak realm described below. Existing installations can reuse their realm and users.
4. From the repository root, run `mvn clean package`. Check that all seven entries in the Maven reactor summary show `SUCCESS`.
5. Start `DiscoveryServerApplication`, then `ProductApplication`, `InventoryApplication`, `OrderApplication` and `ApiGatewayApplication` in your IDE.
6. Check the [Eureka dashboard](http://localhost:8761) for `APIGATEWAY`, `ORDER`, `INVENTORY` and `PRODUCT`. Allow time for registry updates. To test load balancing, run a second copy of Product and confirm that Eureka lists both instances.

### Keycloak setup

Use the `inventory-realm` realm for this application. Keep the Keycloak administration account separate from application users.

| Setting | Local value |
| --- | --- |
| Realm | `inventory-realm` |
| Realm frontend URL | `http://localhost:8180` |
| Gateway JWT issuer | `http://localhost:8180/realms/inventory-realm` |
| Required audience | `gateway` |
| Realm roles | `CUSTOMER`, `STAFF`, `ADMIN`, `MONITORING` |

Create an OpenID Connect client for each caller.

| Client ID | Keycloak settings | Purpose |
| --- | --- | --- |
| `inventory-postman` | Client authentication off, Standard flow on, Authorization Code with PKCE (S256) | Interactive login for API tests |
| `inventory-prometheus` | Client authentication on, Service account roles on, Standard flow and Direct access grants off | Automated collection using client credentials |

1. Create test users and assign their corresponding realm roles. The local examples use `customer-user` for `CUSTOMER`, `staff-user` for `STAFF` and `inventory-admin` for `ADMIN`.
2. Register the exact Postman callback shown in the OAuth setup as a valid redirect URI. The local test used `https://oauth.pstmn.io/v1/callback`.
3. In each client’s dedicated scope, add an **Audience** mapper with **Included Custom Audience** set to `gateway` and **Add to access token** enabled. Ensure the client’s scope permits the required realm roles.
4. For `inventory-prometheus`, assign only the `MONITORING` application role to its service account and include that role in the dedicated scope’s role mappings. Keep its client secret private.

### Get a user token in Postman

Select **Authorization → OAuth 2.0** and configure a new token.

| Field | Value |
| --- | --- |
| Grant type | Authorization Code (With PKCE) |
| Auth URL | `http://localhost:8180/realms/inventory-realm/protocol/openid-connect/auth` |
| Access token URL | `http://localhost:8180/realms/inventory-realm/protocol/openid-connect/token` |
| Client ID | `inventory-postman` |
| Client secret | Leave empty |
| Code challenge method | SHA-256 |
| Scope | `openid profile email` |

Click **Get New Access Token**, sign in and select **Use Token**. Send the access token in the `Authorization: Bearer <access_token>` header. Use a staff or admin account for the complete order walkthrough.

### Prepare sample data

Skip this step if you already have a product for sale and a matching inventory item. The gateway exposes only reads for Product and Inventory. For an empty local database, use the ports shown in Eureka to send the following two requests directly to those services. Use `Content-Type: application/json`.

**Product** · `POST http://localhost:{productPort}/api/v1/createProduct`

```json
{
  "id": 1,
  "productId": 42,
  "productName": "Keyboard",
  "description": "USB keyboard",
  "forSale": true
}
```

**Inventory** · `POST http://localhost:{inventoryPort}/api/v1/createInventory`

```json
{
  "id": 1,
  "itemId": 7,
  "productId": 42,
  "quantity": 10
}
```

The shared `productId` links the records. An order for `itemId` 7 therefore checks the sale status of product 42.

### Test an order

Point Postman at `http://localhost:8080/api/v1`. Use a `STAFF` or `ADMIN` access token for all five steps. A customer can submit an order but cannot list inventory or saved orders.

1. Send `GET /getAllInventory`. Choose an `itemId` with at least one unit in stock and note the associated `productId`.
2. Send `GET /getProductByProductId/{productId}` using that product ID. Check that `forSale` is `true`.
3. Send `GET /getOrders` and choose an unused order `id`. The current entity requires a client-supplied ID.
4. In Postman, send `POST /createOrder` with **Body → raw → JSON**. Replace the example IDs with your values. The date format is `dd/MM/yyyy`.

   ```json
   {
     "id": 101,
     "itemId": 7,
     "orderDate": "21/12/2026",
     "amount": 1
   }
   ```

5. Check the response body for `errorMessage`. A successful response contains the order fields. Send `GET /getOrders` again and look for the new ID, or verify the row in the `orders` table.

### Direct Order API

The [Order controller](order/src/main/java/com/example/order/controller/OrderController.java) also accepts requests at `http://localhost:9002/api/v1`. The gateway exposes the first two operations in this table.

| Method | Endpoint | Description |
| --- | --- | --- |
| GET | `/getOrders` | Retrieve orders |
| POST | `/createOrder` | Validate and create an order |
| PUT | `/updateOrder/{id}` | Update an order |
| DELETE | `/deleteOrder/{id}` | Delete an order |

## Gateway Monitoring

Spring Boot Actuator exposes metrics recorded by Micrometer. The `api-gateway` job collects them every **15 seconds** with a **10-second timeout**. Prometheus uses OAuth 2.0 client credentials to obtain an access token from Keycloak and request a new one as needed. Grafana reads the stored time series through Prometheus’s HTTP API.

| File | Role |
| --- | --- |
| [compose.yaml](monitoring/compose.yaml) | Runs Prometheus on port `9090`, mounts its configuration and secret, and persists metrics |
| [compose.override.yaml](monitoring/compose.override.yaml) | Adds Grafana on port `3000` with its own volume and dashboard files |
| [prometheus.yml](monitoring/prometheus.yml) | Sets the gateway target, collection interval and OAuth token URL |
| [Grafana data source](monitoring/gateway-grafana/datasources/prometheus.yaml) | Connects Grafana to `http://prometheus:9090` |
| [Dashboard provider](monitoring/gateway-grafana/providers/inventory.yaml) | Loads dashboards into the Inventory folder |
| [Dashboard JSON](monitoring/gateway-grafana/boards/api-gateway.json) | Defines the ten panels and their PromQL queries |

### Start Prometheus and Grafana

The local configuration assumes Docker Desktop, a gateway running on the host at port `8080`, and an existing Keycloak container named `inventory-keycloak` with host port `8180` mapped to container port `8080`.

1. From the repository root, enter `monitoring`. Create the external Docker network once and attach Keycloak. Skip each setup command if that step is already complete.

   ```powershell
   Set-Location .\monitoring
   docker network create inventory-metrics
   docker network connect inventory-metrics inventory-keycloak
   ```

2. In Keycloak, open **Clients → inventory-prometheus → Credentials**. Create a local plain text file named `keycloak-secret.txt` beside `compose.yaml` containing only the client secret. Keep this file out of Git. In PowerShell, the following check must return `True` before starting Compose.

   ```powershell
   Test-Path .\keycloak-secret.txt -PathType Leaf
   ```

3. Start both services. Docker Compose automatically reads the override file alongside the base file.

   ```powershell
   docker compose config --services
   docker compose up -d
   docker compose ps
   ```

4. Open [Prometheus Targets](http://localhost:9090/targets). After the first collection, confirm that `api-gateway` shows `UP`. This means the last scrape succeeded. It does not establish the health of the downstream services.
5. Open [Grafana](http://localhost:3000). On a fresh volume, sign in with the initial local Grafana credentials (`admin` / `admin`) and change the password immediately. Open [Inventory API Gateway](http://localhost:3000/d/inventory-gateway/inventory-api-gateway) under **Dashboards → Inventory**.

**How the addresses fit together.** Inside Docker, Prometheus contacts Keycloak at `inventory-keycloak:8080` and reaches the host application at `host.docker.internal:8080`. The realm frontend URL keeps the token issuer consistent with the gateway configuration. Grafana resolves `prometheus` over the shared `inventory-metrics` network. Only Prometheus needs the Keycloak client secret.

### Verify the dashboard

The dashboard refreshes every 15 seconds. The HTTP panels use a two-minute rolling window and exclude URI labels starting with `/actuator` so that monitoring requests do not inflate the displayed API traffic.

| Panel group | What to look for |
| --- | --- |
| Collection | Latest gateway scrape status and time spent collecting metrics |
| HTTP | Requests per minute, 4xx and 5xx rates, and mean response time |
| JVM | Heap and non-heap memory, live threads, daemon threads and blocked threads |
| CPU | Current gateway process CPU usage and its trend |

To reproduce the local traffic check, start Eureka and Product, then send an authenticated `GET http://localhost:8080/api/v1/getProducts` with a customer token. Confirm `200 OK` before repeating the read. The local exercise used a PowerShell loop configured for 100 sequential requests with a 500 ms pause. Watch the traffic and response-time panels during the run. A gap in the average response time is normal when there are no matching requests. This exercise verifies the monitoring path and does not measure concurrent-user capacity.

Try these expressions individually in [Prometheus Query](http://localhost:9090/query).

```promql
up{job="api-gateway"}
```

```promql
jvm_threads_live_threads{job="api-gateway"}
```

```promql
sum by (status) (rate(http_server_requests_seconds_count{job="api-gateway",uri!~"/actuator.*"}[2m])) * 60
```

### Troubleshooting

| Symptom | What to check |
| --- | --- |
| Secret path reports `is a directory` | Check the exact filename with `Get-ChildItem -Name`. Windows may have appended a second `.txt`. Correct the file and run `docker compose up -d --force-recreate prometheus`. |
| Prometheus cannot get a token | Check the client ID, secret and service account settings. Confirm that Keycloak and Prometheus share `inventory-metrics`. |
| Gateway returns `401` | Check token expiry, issuer and the `gateway` audience. |
| Gateway returns `403` on metrics | Check the service account’s `MONITORING` role, its scope mapping and the gateway’s security rules. |
| Grafana shows no data | Check the Prometheus target and the `up` query first. Then check `docker compose logs --tail 50 grafana` from the monitoring folder. |

## Implementation Progress

- [x] Product, Inventory and Order microservices
- [x] MySQL persistence and REST APIs
- [x] Synchronous inter-service communication using WebClient
- [x] Kafka producer, consumer and shared JSON event DTO
- [x] Eureka Server and client registration
- [x] Service-name-based REST URLs and client-side load balancing
- [x] Spring Cloud Gateway with Eureka discovery and load-balanced routes on port `8080`
- [x] Running two Product Service instances
- [x] Testing order creation with Postman
- [x] Exploring service behavior during a Eureka Server outage
- [x] Keycloak access tokens and role-based authorization at the gateway
- [x] Protected Actuator endpoints and a dedicated monitoring service account
- [x] Prometheus and Grafana running through Docker Compose
- [x] Gateway metrics verified in Grafana during a local traffic test
- [ ] [Publish order events after a successful commit](https://github.com/Raygit2024/inventory-management-system/issues/1) using a reliable delivery mechanism such as a transactional outbox
- [ ] [Deduct stock from order events](https://github.com/Raygit2024/inventory-management-system/issues/2) with duplicate-event protection and concurrency control
- [ ] Enforce authentication and authorization within each business service
- [ ] Collect per-instance metrics from downstream services and add alerts
- [ ] Add timeouts, circuit breakers and appropriate retry policies
- [ ] Expand integration testing and automate builds
- [ ] Containerize the complete application stack

The [project roadmap](docs/ROADMAP.md) outlines the longer-term plan. The checklist above reflects the current implementation.

## Author

**Rayid Hussain** — Computer Engineering undergraduate, University of Peradeniya.

[GitHub repository](https://github.com/Raygit2024/inventory-management-system)
