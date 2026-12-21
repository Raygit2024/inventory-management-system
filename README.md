# Inventory Management System

A Java 17 and Spring Boot backend for managing products, tracking stock and placing orders. Clients use Spring Cloud Gateway on port `8080` to reach the Order, Inventory and Product services.

[Architecture](#system-architecture) · [Gateway routes](#gateway-routes) · [Run locally](#getting-started) · [Test an order](#test-an-order) · [Roadmap](docs/ROADMAP.md)

## Project Overview

The project separates business responsibilities into three independently running services. Product manages the catalogue and sale availability. Inventory tracks the quantity of each item and its associated product. Order checks both services before saving an order in MySQL.

The gateway gives clients a stable address even when Product and Inventory start on different ports. Inside the system, Order calls those services directly using a load-balanced WebClient. Apache Kafka carries order events to Inventory asynchronously.

This ongoing project explores how service discovery, load balancing and event delivery work together in a distributed system.

## System Architecture

This example runs two Product instances. The arrows to them show alternative destinations. **Each Product request goes to one instance.**

```mermaid
flowchart TD
    C["Client / Postman"] --> G["API Gateway (8080) + Spring Cloud LoadBalancer"]
    G -->|GET and POST| O["Order Service (9002) + Spring Cloud LoadBalancer"]
    G -->|GET| I["Inventory Service"]
    G -->|GET| P1["Product instance 1"]
    G -->|GET| P2["Product instance 2"]
    O -- WebClient ---> I
    O -- WebClient ---> P1
    O -- WebClient ---> P2
    O -->|Publish| T["Kafka (9092)"]
    T -->|order_event| I
    O --> OD[("MySQL orders")]
    I --> IDB[("MySQL inventory")]
    P1 --> PD[("MySQL product")]
    P2 --> PD
    G -.-> E["Eureka Server (8761)"]
    O -.-> E
    I -.-> E
    P1 -.-> E
    P2 -.-> E
    classDef default fill:white,stroke:black,color:black
```

- **HTTP requests** enter through the gateway. The gateway and Order each run Spring Cloud LoadBalancer internally. When creating an order, Order uses WebClient to call Inventory first and then one Product instance directly.
- **Dashed arrows** show each application's connection to Eureka. Instances register and send heartbeats. The gateway and Order use cached registry information to find service addresses. Business requests go directly to the selected instances.
- **Kafka** carries `order_event` messages from Order to Inventory. Order starts publishing before it validates the order. Inventory currently logs each event.
- **Cylinders** represent the three MySQL databases. Both Product instances use the same `product` database.

## Microservices and Modules

| Module | Responsibility | Port |
| --- | --- | --- |
| `apiGateway` | Matches the request path and HTTP method, then forwards the request to a service instance. | `8080` |
| `product` | Manages product information and sale availability across one or more instances. | Dynamic (`0`) |
| `inventory` | Manages stock quantities and receives order events from Kafka. | Dynamic (`0`) |
| `order` | Publishes order events, checks inventory and sale availability, and persists valid orders. | `9002` |
| `discoveryServer` | Maintains the Eureka registry of available service instances. | `8761` |
| `base` | Shared Java DTOs for inter-service event contracts, including `OrderEventDTO`. | Not applicable |

## Gateway Routes

Use `http://localhost:8080/api/v1` as the base URL in Postman. The [gateway configuration](apiGateway/src/main/resources/application.properties) defines four routing rules covering six endpoints.

| Method | Path after `/api/v1` | Destination | Operation |
| --- | --- | --- | --- |
| POST | `/createOrder` | `lb://order` | Submit an order |
| GET | `/getOrders` | `lb://order` | List saved orders |
| GET | `/getProducts` | `lb://product` | List products |
| GET | `/getProductByProductId/{productId}` | `lb://product` | Look up a product by its product ID |
| GET | `/getAllInventory` | `lb://inventory` | List inventory records |
| GET | `/getItemById/{itemId}` | `lb://inventory` | Look up stock by item ID |

The gateway matches both `Path` and `Method`, then forwards the original path to the service named in the `lb://` URI. Product and Inventory each have one rule that accepts two GET paths. The two Order rules share the ID `order-service`, so use the method and path to distinguish them in the configuration.

For example, `GET /api/v1/getItemById/7` goes straight from the gateway to Inventory. A `POST /api/v1/createOrder` goes to Order, which then calls Inventory and Product itself.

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
| Docker | Running the Kafka broker locally during development |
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

1. The client sends `POST /api/v1/createOrder` to the gateway on port `8080`. The `lb://order` route forwards the request to an Order instance.
2. [OrderController](order/src/main/java/com/example/order/controller/OrderController.java) asks the Kafka producer to send an `OrderEventDTO` to `order_event` before calling `saveOrder`.
3. [OrderService](order/src/main/java/com/example/order/service/OrderService.java) calls Inventory with the requested `itemId`. Inventory returns the stock quantity and the associated `productId`.
4. Order uses that `productId` to ask a Product instance whether the product is for sale.
5. If stock is sufficient and the product is for sale, Order saves the order in MySQL. Otherwise, it returns an error message. The gateway passes the response back to the client.

> **Current Kafka behavior.** The [Inventory consumer](inventory/src/main/java/com/example/inventory/kafka/OrderConsumer.java) logs the event asynchronously. A rejected order can still produce a log entry because publication starts before validation. Check the saved orders to confirm success. Stock deduction is still pending.

## Service Discovery and Load Balancing

The gateway and all three business services register with the same Eureka server.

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
| [apiGateway/](apiGateway/) | Gateway application and route configuration |
| [base/](base/) | Shared event DTOs |
| [discoveryServer/](discoveryServer/) | Eureka Server |
| [inventory/](inventory/) | Inventory API, persistence and Kafka consumer |
| [order/](order/) | Order API, WebClient and Kafka producer |
| [product/](product/) | Product API and persistence |
| [docs/](docs/) | [Draft roadmap](docs/ROADMAP.md) and [roadmap PDF](docs/Inventory-System-Roadmap.pdf) |
| [pom.xml](pom.xml) | Parent Maven project and dependency management |
| [README.md](README.md) | Current architecture, setup and API examples |

## Getting Started

### Prerequisites

- JDK 17 and Maven
- MySQL running locally on port `3306`
- Apache Kafka running on port `9092` (for example, in Docker)
- IntelliJ IDEA or another Java IDE
- Postman or another HTTP client

### Build and run

```bash
git clone https://github.com/Raygit2024/inventory-management-system.git
cd inventory-management-system
```

1. Start MySQL and Kafka. Configure local MySQL credentials for the three business services. Use the `orders`, `inventory` and `product` databases and keep real credentials out of version control.
2. Check the module list in the parent [pom.xml](pom.xml) before importing the Maven project. The current file lists `apiGateway` twice. Keep just one `<module>apiGateway</module>` entry in your local checkout.
3. Start `DiscoveryServerApplication` first. Then run `ProductApplication`, `InventoryApplication`, `OrderApplication` and `ApiGatewayApplication` in your IDE.
4. Open the [Eureka dashboard](http://localhost:8761) and check that `APIGATEWAY`, `ORDER`, `INVENTORY` and `PRODUCT` are up. Allow time for the clients to refresh their registries.
5. To test load balancing, enable multiple instances in the Product run configuration and launch a second copy. Verify that Eureka shows two Product instances. Product and Inventory use `server.port=0` to select available ports.

The [roadmap](docs/ROADMAP.md) tracks a packaging issue that can prevent `mvn clean install` from completing. For local development, launch the main classes individually as described above.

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

Point Postman at `http://localhost:8080/api/v1`. All requests in this test go through the gateway.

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
- [ ] [Publish order events after a successful commit](https://github.com/Raygit2024/inventory-management-system/issues/1) using a reliable delivery mechanism such as a transactional outbox
- [ ] [Deduct stock from order events](https://github.com/Raygit2024/inventory-management-system/issues/2) with duplicate-event protection and concurrency control
- [ ] Add authentication and authorization to the gateway and services
- [ ] Add timeouts, circuit breakers and appropriate retry policies
- [ ] Add centralized observability, integration tests and automated builds
- [ ] Containerize the complete application stack

See the [project roadmap](docs/ROADMAP.md) for planned milestones, including Keycloak, Prometheus, Grafana and Docker Compose.

## Author

**Rayid Hussain** — Computer Engineering undergraduate, University of Peradeniya.

[GitHub repository](https://github.com/Raygit2024/inventory-management-system)
