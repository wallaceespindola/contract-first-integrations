![Contract-First Integrations](docs/images/devto-featured-contract-first.png)

# Contract-First Integrations


![Java](https://img.shields.io/badge/Built_with-Java21-blue)
![Junit5](https://img.shields.io/badge/Tested_with-Junit5-teal)
![Spring](https://img.shields.io/badge/Structured_by-SpringBoot-lemon)
![Maven](https://img.shields.io/badge/Powered_by-Maven-pink)
![Swagger](https://img.shields.io/badge/Docs_by-Swagger-yellow)
![OpenAPI](https://img.shields.io/badge/Specs_by-OpenAPI-purple)
![Kafka](https://img.shields.io/badge/Events_by-Kafka-brown)
![Avro](https://img.shields.io/badge/Schemas_by-Avro-darkgreen)
[![CI](https://github.com/wallaceespindola/contract-first-integrations/actions/workflows/ci.yml/badge.svg)](https://github.com/wallaceespindola/contract-first-integrations/actions/workflows/ci.yml)
[![CodeQL](https://github.com/wallaceespindola/contract-first-integrations/actions/workflows/codeql.yml/badge.svg)](https://github.com/wallaceespindola/contract-first-integrations/actions/workflows/codeql.yml)
[![License](https://img.shields.io/badge/License-Apache%202.0-orange.svg)](https://opensource.org/licenses/Apache-2.0)

## Table of Contents

- [Introduction](#introduction)
- [🎯 What is Contract-First?](#-what-is-contract-first)
- [🚀 Quick Start](#-quick-start)
- [📋 Features](#-features)
- [🏗️ Architecture](#️-architecture)
- [📁 Project Structure](#-project-structure)
- [🛠️ Makefile Commands](#️-makefile-commands)
- [🧪 Testing](#-testing)
- [🔑 Key Patterns Demonstrated](#-key-patterns-demonstrated)
- [📚 API Documentation](#-api-documentation)
- [🔧 Technology Stack](#-technology-stack)
- [📖 Further Reading](#-further-reading)
- [📄 License](#-license)
- [👤 Author](#-author)
- [🤝 Contributing](#-contributing)
- [⭐ Show your support](#-show-your-support)

## Introduction

Reference implementation demonstrating **contract-first** (API-first / schema-first) development patterns for systems integration. 

For that purpose, we will build a simple order management system with the following technologies: Apache Kafka for event streaming, PostgreSQL for data persistence, Apache Avro for event serialization, Confluent Schema Registry for schema governance,  and Spring Boot for the application layer. 

The project emphasizes best practices in API design, schema evolution, idempotency, and error handling.

## 🎯 What is Contract-First?

Contract-first is an approach where you **define the integration boundary first** (the contract), then implement code that conforms to it. This repository demonstrates three types of contracts:

1. **REST API Contracts** (OpenAPI 3.0)
2. **Kafka Event Contracts** (Apache Avro + Schema Registry)
3. **Database Contracts** (Flyway migrations)

**Key Principle:** The contract is the single source of truth. Code, documentation, SDKs, mocks, and tests are all derived from contracts.

```mermaid
graph LR
    subgraph Contracts["📄 Contracts — Source of Truth"]
        OpenAPI["OpenAPI 3.0 YAML\norders-api.v1.yaml"]
        Avro["Avro Schema\nOrderCreated.v1.avsc"]
        SQL["Flyway SQL\nV1__create_orders.sql"]
    end

    subgraph Generated["⚡ Generated Artifacts"]
        Controller["Java Interface\n(Server Stub)"]
        DTO["Java Records\n(Request / Response DTOs)"]
        AvroClass["Java Classes\n(Avro POJOs)"]
        DBSchema["DB Schema\n(Tables & Indexes)"]
    end

    subgraph Teams["👥 Parallel Development"]
        Provider["🏭 Provider Team\nImplements stub"]
        Consumer["🛒 Consumer Team\nUses client SDK"]
    end

    OpenAPI -->|"openapi-generator"| Controller
    OpenAPI -->|"openapi-generator"| DTO
    Avro -->|"avro-maven-plugin"| AvroClass
    SQL -->|"Flyway migrate"| DBSchema

    Controller --> Provider
    DTO --> Provider
    DTO --> Consumer
    AvroClass --> Provider
    AvroClass --> Consumer

    classDef contractNode fill:#f3d9fa,stroke:#9c36b5,color:#000,stroke-width:2px
    classDef genNode fill:#d3f9d8,stroke:#2f9e44,color:#000,stroke-width:2px
    classDef teamNode fill:#dbe4ff,stroke:#3b5bdb,color:#000,stroke-width:2px

    class OpenAPI,Avro,SQL contractNode
    class Controller,DTO,AvroClass,DBSchema genNode
    class Provider,Consumer teamNode
```

## 🚀 Quick Start

### Prerequisites

- Java 25+
- Maven 3.8+
- Docker & Docker Compose

### Run with Docker Compose

```bash
# Start full stack (PostgreSQL, Kafka in KRaft mode, Schema Registry, App)
make compose

# Access the application
open http://localhost:8080/
open http://localhost:8080/swagger-ui.html
```

### Local Development

```bash
# 1. Install dependencies and generate Avro classes
make setup

# 2. Start infrastructure (PostgreSQL, Kafka, Schema Registry)
docker compose up postgres kafka schema-registry -d

# 3. Run application
make dev

# 4. Test the API
curl -X POST http://localhost:8080/v1/orders \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "CUST-123",
    "idempotencyKey": "test-key-001",
    "items": [{"sku": "SKU-001", "quantity": 2}]
  }'
```

## 📋 Features

### ✅ REST API (OpenAPI Contracts)

- **POST /v1/orders** - Create order with idempotency support
- **GET /v1/orders/{orderId}** - Retrieve order by ID
- **Idempotency**: Safe request retries using `idempotencyKey`
- **Error Handling**: Standardized `ErrorResponse` with correlation IDs
- **Swagger UI**: Interactive API documentation

### ✅ Kafka Events (Avro Schemas)

- **OrderCreated** events with backward-compatible schema evolution
- **Schema Registry**: Confluent Schema Registry for schema governance
- **Idempotent Consumers**: Event deduplication using `eventId`
- **Dead Letter Queue**: Failed message handling with debugging info

### ✅ Database (Flyway Migrations)

- **Versioned migrations**: V1 (initial schema), V2 (add source column)
- **Schema evolution**: Expand/migrate/contract pattern
- **Idempotency tracking**: Tables for REST and Kafka idempotency

## 🏗️ Architecture

```mermaid
graph TD
    Client["🖥️ Client / Consumer"]

    subgraph AppLayer["⚙️ Spring Boot Application"]
        REST["📋 REST Controller<br/>POST /v1/orders · GET /v1/orders/{id}"]
        OrderService["🔧 OrderService<br/>Idempotency · Order Creation · Events"]
        KafkaConsumer["📨 Kafka Consumer<br/>OrderCreatedListener"]
    end

    subgraph DataLayer["💾 Infrastructure"]
        PostgreSQL[("🗄️ PostgreSQL 17<br/>orders · order_items<br/>idempotency_keys · processed_events")]
        KafkaBroker[("📡 Kafka Broker<br/>+ Confluent Schema Registry")]
    end

    Client -->|"HTTP POST / GET"| REST
    REST --> OrderService
    OrderService -->|"persist"| PostgreSQL
    OrderService -->|"publish OrderCreated"| KafkaBroker
    KafkaBroker -.->|"consume"| KafkaConsumer
    KafkaConsumer --> OrderService

    classDef clientNode fill:#dbe4ff,stroke:#3b5bdb,color:#1a1a2e,stroke-width:2px
    classDef apiNode fill:#d3f9d8,stroke:#2f9e44,color:#1a1a2e,stroke-width:2px
    classDef serviceNode fill:#c3fae8,stroke:#0ca678,color:#1a1a2e,stroke-width:2px
    classDef consumerNode fill:#fff3bf,stroke:#f59f00,color:#1a1a2e,stroke-width:2px
    classDef dbNode fill:#e8eaf6,stroke:#3949ab,color:#1a1a2e,stroke-width:2px
    classDef brokerNode fill:#fff3e0,stroke:#e67700,color:#1a1a2e,stroke-width:2px

    class Client clientNode
    class REST apiNode
    class OrderService serviceNode
    class KafkaConsumer consumerNode
    class PostgreSQL dbNode
    class KafkaBroker brokerNode
```

## 📁 Project Structure

```
contract-first-integrations/
├── contracts/                   # First-class contract artifacts
│   ├── openapi/
│   │   └── orders-api.v1.yaml   # REST API contract
│   ├── events/
│   │   ├── avro/
│   │   │   ├── OrderCreated.v1.avsc
│   │   │   └── DeadLetterEnvelope.v1.avsc
│   │   ├── topics.md            # Topic semantics
│   │   └── asyncapi.yaml        # AsyncAPI documentation
│   └── db/
│       └── flyway/
│           ├── V1__create_orders.sql
│           └── V2__add_order_source.sql
├── src/main/java/
│   └── com/example/contractfirst/
│       ├── config/              # Spring configuration
│       ├── controller/          # REST controllers
│       ├── service/             # Business logic
│       ├── repository/          # Data access
│       ├── entity/              # JPA entities
│       ├── dto/                 # Java Record DTOs
│       ├── kafka/               # Kafka producers/consumers
│       ├── mapper/              # Entity/DTO mappers
│       └── exception/           # Custom exceptions
├── docker-compose.yml           # Full stack infrastructure
├── Makefile                     # Build commands
└── README.md
```

## 🛠️ Makefile Commands

```bash
make setup       # Install dependencies and generate Avro sources
make contracts   # Generate Java classes from Avro schemas
make dev         # Run application locally
make test        # Run tests
make test-cov    # Run tests with coverage report
make build       # Build JAR file
make docker      # Build Docker image
make compose     # Start full stack with docker-compose
make down        # Stop docker-compose stack
make clean       # Clean build artifacts
```

### Development Helpers

```bash
make logs              # View application logs
make kafka-topics      # List Kafka topics
make kafka-consume     # Consume OrderCreated events
make db-connect        # Connect to PostgreSQL
make db-migrate        # Run Flyway migrations
make db-info           # Show migration status
```

## 🧪 Testing

### Run Tests

```bash
# Run all tests
make test

# Run with coverage
make test-cov
open target/site/jacoco/index.html
```

### Test the REST API

```bash
# Create order
curl -X POST http://localhost:8080/v1/orders \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "CUST-123",
    "idempotencyKey": "unique-key-001",
    "items": [
      {"sku": "SKU-001", "quantity": 2},
      {"sku": "SKU-002", "quantity": 1}
    ]
  }'

# Get order
curl http://localhost:8080/v1/orders/ORD-XXXXX

# Test idempotency (same key, same payload → returns cached result)
curl -X POST http://localhost:8080/v1/orders \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "CUST-123",
    "idempotencyKey": "unique-key-001",
    "items": [
      {"sku": "SKU-001", "quantity": 2},
      {"sku": "SKU-002", "quantity": 1}
    ]
  }'

# Test idempotency conflict (same key, different payload → 409 Conflict)
curl -X POST http://localhost:8080/v1/orders \
  -H "Content-Type: application/json" \
  -d '{
    "customerId": "CUST-999",
    "idempotencyKey": "unique-key-001",
    "items": [{"sku": "SKU-999", "quantity": 5}]
  }'
```

### Verify Kafka Events

```bash
# List topics
make kafka-topics

# Consume OrderCreated events
make kafka-consume

# Check Schema Registry
curl http://localhost:8081/subjects
curl http://localhost:8081/subjects/orders.order-created.v1-value/versions
```

### Verify Database

```bash
# Connect to PostgreSQL
make db-connect

# Query tables
SELECT * FROM orders;
SELECT * FROM order_items;
SELECT * FROM idempotency_keys;
SELECT * FROM processed_events;
```

## 🔑 Key Patterns Demonstrated

### 1. REST API Idempotency

- Client sends `idempotencyKey` with POST requests
- Service hashes request body and stores with key
- Duplicate key + same hash → return cached response (safe retry)
- Duplicate key + different hash → return 409 Conflict

```mermaid
sequenceDiagram
    participant C as Client
    participant A as REST API
    participant S as OrderService
    participant D as PostgreSQL

    C->>A: POST /v1/orders (idempotencyKey: "key-001")
    activate A
    A->>S: createOrder(request)
    activate S
    S->>D: SELECT WHERE idempotency_key = 'key-001'
    D-->>S: ∅ Not found
    S->>D: INSERT order + idempotency record
    D-->>S: ✓ Saved
    S-->>A: OrderResponse
    deactivate S
    A-->>C: 201 Created
    deactivate A

    Note over C,D: Safe retry — same key replayed

    C->>A: POST /v1/orders (idempotencyKey: "key-001")
    activate A
    A->>S: createOrder(request)
    activate S
    S->>D: SELECT WHERE idempotency_key = 'key-001'
    D-->>S: ✓ Cached response found
    S-->>A: Cached OrderResponse
    deactivate S
    A-->>C: 200 OK (cached)
    deactivate A
```

### 2. Kafka Consumer Idempotency

- Events include `eventId` (UUID)
- Consumer checks `processed_events` table before processing
- Already processed → skip (prevents duplicate billing, etc.)

### 3. Schema Evolution (Backward Compatible)

- Avro field `source` is nullable with default
- Old consumers ignore new field (forward compatible)
- New consumers handle missing field (backward compatible)
- Schema Registry enforces compatibility

### 4. Error Handling

- All `ErrorResponse` includes `traceId` for correlation
- Standardized error codes: `VALIDATION_ERROR`, `NOT_FOUND`, `CONFLICT`, `INTERNAL_ERROR`
- Dead Letter Queue for poison messages

## 📚 API Documentation

- **Swagger UI**: [http://localhost:8080/swagger-ui.html](http://localhost:8080/swagger-ui.html)
- **OpenAPI Spec**: [http://localhost:8080/v3/api-docs](http://localhost:8080/v3/api-docs)
- **Health Check**: [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)
- **Info**: [http://localhost:8080/actuator/info](http://localhost:8080/actuator/info)
- **Static Page**: [http://localhost:8080/](http://localhost:8080/)

## 🔧 Technology Stack

- **Java 25** (current LTS)
- **Spring Boot 4.2** (Web MVC, Data JPA, Actuator, Kafka, Flyway)
- **PostgreSQL 17** (Database)
- **Apache Kafka 4.x via Confluent Platform 8.4.1, KRaft mode** (Event streaming)
- **Apache Avro 1.12.1** (Event serialization)
- **Confluent Schema Registry 8.4.1** (Schema governance)
- **Flyway** (Database migrations)
- **Lombok 1.18.46** (Boilerplate reduction)
- **springdoc-openapi 2.8.1** (Swagger UI)
- **Testcontainers 2.0.5** (Integration testing)

## 📖 Further Reading

- [OpenAPI Specification](https://spec.openapis.org/oas/latest.html)
- [Apache Avro Documentation](https://avro.apache.org/docs/current/)
- [Flyway Migrations](https://flywaydb.org/documentation/)
- [Kafka Idempotent Producer](https://kafka.apache.org/documentation/#producerconfigs_enable.idempotence)
- [Schema Registry](https://docs.confluent.io/platform/current/schema-registry/index.html)

## 📄 License

This project is licensed under the Apache License 2.0 - see the [LICENSE](LICENSE) file for details.

## 👤 Author

- **Name:** Wallace Espindola - Software Engineer Sr. / Solution Architect / Java & Python Dev
- **Contact:** [wallace.espindola@gmail.com](mailto:wallace.espindola@gmail.com)
- **LinkedIn:** [linkedin.com/in/wallaceespindola](https://www.linkedin.com/in/wallaceespindola/)
- **GitHub:** [github.com/wallaceespindola](https://github.com/wallaceespindola/)
- **Speaker Deck:** [speakerdeck.com/wallacese](https://speakerdeck.com/wallacese)

## 🤝 Contributing

Contributions, issues, and feature requests are welcome!

## ⭐ Show your support

Give a ⭐️ if this project helped you understand contract-first development!
