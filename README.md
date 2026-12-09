# Inventory Management System

A Java and Spring Boot backend project that explores microservice architecture through product management, inventory tracking and order processing. The system combines synchronous REST communication, asynchronous Kafka messaging, dynamic service discovery and client-side load balancing.

## Project Overview

The project separates business responsibilities into three independently running services: Product, Inventory and Order. When a new order is requested, the Order Service retrieves inventory information, checks the associated product's availability for sale and verifies that sufficient stock exists before saving the order.

Netflix Eureka allows services to register and discover one another without hardcoded service addresses. Multiple instances of the Product Service can run simultaneously, with Spring Cloud LoadBalancer distributing requests between them. Apache Kafka provides an asynchronous communication channel between the Order and Inventory services.

This is an ongoing backend engineering project focused on learning and applying distributed systems concepts in practice.

## System Architecture

```mermaid
%%{init: {'theme':'neutral','themeVariables':{'primaryColor':'#ffffff','primaryTextColor':'#000000','primaryBorderColor':'#000000','lineColor':'#000000','secondaryColor':'#ffffff','tertiaryColor':'#ffffff','clusterBkg':'#ffffff','clusterBorder':'#000000','edgeLabelBackground':'#ffffff','background':'#ffffff'}}}%%
flowchart TD
    Client["Client / Postman"] -->|REST API| Order["Order Service :9002<br/>WebClient + LoadBalancer<br/>Kafka Producer"]
    subgraph Registry["Service Discovery"]
        Eureka["Netflix Eureka Server :8761<br/>Service Registry"]
    end
    subgraph Products["Product Service - multiple instances"]
        P1["Product Instance 1<br/>Dynamic port"]
        P2["Product Instance 2<br/>Dynamic port"]
    end
    Inventory["Inventory Service<br/>Dynamic port<br/>Kafka Consumer"]
    Kafka["Apache Kafka :9092<br/>order_event topic"]
    ODB[("MySQL<br/>orders")]
    IDB[("MySQL<br/>inventory")]
    PDB[("MySQL<br/>product")]
    Order -->|REST: inventory| Inventory
    Order -->|REST: selected instance| P1
    Order -->|REST: selected instance| P2
    Order -.->|Register / discover| Eureka
    Inventory -.->|Register / heartbeat| Eureka
    P1 -.->|Register / heartbeat| Eureka
    P2 -.->|Register / heartbeat| Eureka
    Order -->|Publish event| Kafka
    Kafka -->|Consume event| Inventory
    Order --- ODB
    Inventory --- IDB
    P1 --- PDB
    P2 --- PDB
    classDef mono fill:#ffffff,stroke:#000000,color:#000000,stroke-width:1.4px;
    class Client,Order,Eureka,P1,P2,Inventory,Kafka,ODB,IDB,PDB mono;
    style Registry fill:#ffffff,stroke:#000000,color:#000000
    style Products fill:#ffffff,stroke:#000000,color:#000000
    linkStyle default stroke:#000000,color:#000000;
```

Solid directed arrows represent REST requests or Kafka event flow; dashed arrows represent service registration and discovery. Database links represent persistence. The two Product Service instances share the same product database. The Order Service sends REST requests directly to the selected service instance, not through Eureka.

## Microservices and Modules

| Module | Responsibility | Port |
| --- | --- | --- |
| `product` | Manages product information and sale availability; supports multiple running instances. | Dynamic (`0`) |
| `inventory` | Manages stock quantities and receives order events from Kafka. | Dynamic (`0`) |
| `order` | Validates order requests against Inventory and Product services, persists orders and publishes order events. | `9002` |
| `discoveryServer` | Maintains the Eureka registry of available service instances. | `8761` |
| `base` | Shared Java DTOs for inter-service event contracts, including `OrderEventDTO`. | Not applicable |

## Technologies Used

| Technology | Purpose |
| --- | --- |
| Java 17 | Backend programming language |
| Spring Boot | Microservice development and auto-configuration |
| Spring MVC / REST APIs | HTTP endpoints for business operations |
| Spring WebFlux WebClient | Synchronous request-response communication using WebClient with `.block()` |
| Spring Cloud Netflix Eureka | Service registration and discovery |
| Spring Cloud LoadBalancer | Client-side load balancing across available instances |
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

- **Microservices and separation of concerns:** product, inventory and order responsibilities are separated into individual services.
- **Synchronous communication:** the Order Service requests data through REST APIs and waits for the responses needed to validate an order.
- **Asynchronous communication:** Kafka decouples event production from event consumption using a topic and consumer group.
- **Service registration and discovery:** Eureka clients register their service names and addresses, send heartbeats and fetch registry information.
- **Client-side load balancing:** a load-balanced `WebClient.Builder` resolves logical service names to available instances.
- **Horizontal scaling:** multiple instances of a service can run under the same registered name with dynamically assigned ports.
- **Registry caching and resilience:** existing clients can use previously discovered instances during a temporary Eureka outage, subject to cache freshness and service availability.
- **Dependency injection and layered architecture:** controllers, services, repositories, configuration classes and messaging components have separate responsibilities.
- **DTOs and serialization:** shared event contracts allow producer and consumer applications to exchange structured JSON data.
- **Database separation:** each business service uses its own logical MySQL database.

## Order Processing Workflow

1. A client sends a `POST /api/v1/createOrder` request to the Order Service.
2. The current controller publishes a demonstration order event to Kafka.
3. The Order Service queries `http://inventory/api/v1/getItemById/{itemId}` using its load-balanced WebClient.
4. The returned inventory information provides the associated product ID and stock quantity.
5. The Order Service queries `http://product/api/v1/getProductByProductId/{productId}`. Spring Cloud LoadBalancer selects an available Product Service instance.
6. The Order Service checks stock quantity and whether the product is for sale. Valid orders are saved to the orders database; invalid requests return an error response.
7. Independently, the Inventory Service's Kafka listener receives and logs the event. Kafka consumption is asynchronous and is not required to finish before the REST response.

> **Current implementation boundary:** Kafka publishing currently occurs before order validation and persistence. The event contains `message` and `status` fields, and the consumer logs it rather than deducting stock. Reliable post-commit event publication and inventory updates are future improvements, not completed features.

## Service Discovery and Load Balancing

Each business service has a registered application name, and its Eureka client is configured with the discovery server address:

```properties
eureka.client.service-url.defaultZone=http://localhost:8761/eureka
```

The Order Service uses a load-balanced WebClient builder:

```java
@Bean
@LoadBalanced
public WebClient.Builder webClientBuilder() {
    return WebClient.builder();
}
```

Instead of hardcoded target addresses, requests use logical service names:

```text
http://inventory/api/v1/getItemById/{itemId}
http://product/api/v1/getProductByProductId/{productId}
```

Eureka supplies instance information, Spring Cloud LoadBalancer selects an instance, and WebClient performs the HTTP request. This allows the Product Service to scale horizontally without changing the Order Service URLs.

## Kafka Event Communication

| Setting | Value |
| --- | --- |
| Broker | `localhost:9092` |
| Topic | `order_event` |
| Producer | Order Service (`KafkaTemplate`) |
| Consumer | Inventory Service (`@KafkaListener`) |
| Consumer group | `inventory` |
| Payload | Shared `OrderEventDTO` serialized as JSON |

The consumer uses an error-handling deserializer around the JSON deserializer. The current messaging implementation demonstrates event publication, broker delivery and consumer-side logging.

## Repository Structure

```text
inventory-management-system/
├── base/               # Shared event DTOs
├── discoveryServer/    # Eureka Server
├── inventory/          # Inventory API, persistence and Kafka consumer
├── order/              # Order API, WebClient and Kafka producer
├── product/            # Product API and persistence
├── pom.xml             # Parent Maven project and dependency management
└── README.md
```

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
mvn clean install
```

Configure valid local MySQL credentials for the three business services before startup. The configured databases are `orders`, `inventory` and `product`. Keep real credentials out of version control.

Start MySQL and Kafka, then launch the Discovery Server, Product Service, Inventory Service and Order Service using their Spring Boot main classes. To run a second Product Service instance, enable multiple instances in your IDE run configuration and launch it again. The Product and Inventory services use `server.port=0` to select available ports automatically.

Open the Eureka dashboard at <http://localhost:8761> and verify that `ORDER`, `INVENTORY` and `PRODUCT` are registered, with two Product instances when both are running.

### Test the Order API

Base URL: `http://localhost:9002/api/v1`

| Method | Endpoint | Description |
| --- | --- | --- |
| GET | `/getOrders` | Retrieve orders |
| POST | `/createOrder` | Validate and create an order |
| PUT | `/updateOrder/{id}` | Update an order |
| DELETE | `/deleteOrder/{id}` | Delete an order |

Create valid product and inventory records before testing order creation. Send requests using Postman, inspect service logs and verify the resulting database records.

## Implementation Progress

- [x] Product, Inventory and Order microservices
- [x] MySQL persistence and REST APIs
- [x] Synchronous inter-service communication using WebClient
- [x] Kafka producer, consumer and shared JSON event DTO
- [x] Eureka Server and client registration
- [x] Service-name-based REST URLs and client-side load balancing
- [x] Running two Product Service instances
- [x] Testing order creation with Postman
- [x] Exploring service behavior during a Eureka Server outage
- [ ] Publish order events only after successful persistence (consider the transactional outbox pattern)
- [ ] Implement reliable stock deduction with duplicate-event protection and concurrency control
- [ ] Introduce an API gateway and authentication/authorization
- [ ] Add timeouts, circuit breakers and appropriate retry policies
- [ ] Add centralized observability, integration tests and automated builds
- [ ] Containerize the complete application stack

## Author

**Rayid Hussain** — Computer Engineering undergraduate, University of Peradeniya.

[GitHub repository](https://github.com/Raygit2024/inventory-management-system)
