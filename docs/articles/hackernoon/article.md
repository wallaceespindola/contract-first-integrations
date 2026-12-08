<!--
HackerNoon metadata (adapted republish)
Title: Stop Waiting on the Other Team: Contract-First on Spring Boot 4
Canonical (first published): https://medium.com/@wallaceespindola/complete-guide-to-contract-first-integration-with-spring-boot-92d1d9caf70a
Original on HackerNoon: No
Category: Software Engineering
Tags: spring boot, java, api design, openapi, kafka, microservices, software architecture, flyway
Meta description: Write the OpenAPI, Avro and Flyway contracts first and both teams build in parallel. Updated for Java 25, Spring Boot 4.2 and Jackson 3.
tldr: Integration work stalls when one team waits for the other's code. Write the contracts first (OpenAPI for REST, Avro for Kafka, Flyway for the database), let CI guard them, and both sides build in parallel. This version runs on Java 25 and Spring Boot 4.2.
Featured image: banner.jpg (1400x600)
-->

# Stop Waiting on the Other Team: Contract-First on Spring Boot 4

**TL;DR:** Integration work stalls when one team waits for the other's code. Write the contracts first (OpenAPI for REST, Avro for Kafka, Flyway for the database), let CI guard them, and both sides build in parallel. This version runs on Java 25 and Spring Boot 4.2.

Picture the standup. The frontend team is "blocked on the orders API". The orders team is "blocked on the billing event format". Billing is "waiting to see what the database looks like". Everyone is busy. Nobody is shipping. It's a deadlock, just with more Jira tickets.

The fix is boring, which is why it works: agree on the shape of every boundary **before** anyone writes the implementation. The contract becomes the single source of truth. Mocks, client SDKs, docs and tests all come from it, and both sides build at the same time against the same file.

There are three boundaries in a typical service, and each one gets its own contract:

| Boundary | Contract | Guarded by |
| --- | --- | --- |
| REST API | OpenAPI 3.2 YAML | breaking-change diff in CI |
| Kafka events | Avro schema | Schema Registry compatibility check |
| Database | Flyway migrations | `validate-on-migrate` at startup |

![Contract-first flow: OpenAPI, Avro and Flyway contracts live in one contracts folder; CI checks each one for breaking changes; the provider team and the consumer team then build in parallel against the same contracts, each with generated mocks, models and migrations](diagrams/contract-flow.png)

All the code below lives in the companion repo, which I've just moved to **Java 25, Spring Boot 4.2, Jackson 3 and Testcontainers 2**. Spring Boot 3.5 left open-source support in June 2026, so if your copy of this pattern still says "Boot 3.4+", it's time.

## What you need

- Java 25 (the current LTS)
- Spring Boot 4.2
- Apache Kafka with Confluent Schema Registry
- PostgreSQL
- Maven 3.9+

## Part 1: The REST contract (OpenAPI)

Start with the YAML, not the controller. `contracts/openapi/orders-api.v1.yaml`:

```yaml
openapi: 3.2.0
info:
  title: Orders API
  version: 1.0.0

paths:
  /v1/orders:
    post:
      operationId: createOrder
      requestBody:
        required: true
        content:
          application/json:
            schema:
              $ref: '#/components/schemas/CreateOrderRequest'
      responses:
        '201':
          description: Order created
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/OrderResponse'
        '400':
          description: Validation error
          content:
            application/json:
              schema:
                $ref: '#/components/schemas/ErrorResponse'
        '409':
          description: Idempotency conflict

components:
  schemas:
    CreateOrderRequest:
      type: object
      required: [customerId, items]
      properties:
        customerId:
          type: string
          example: CUST-123456
        idempotencyKey:
          type: string
          description: Optional key for safe retries
        items:
          type: array
          minItems: 1
          items:
            $ref: '#/components/schemas/OrderItem'
    OrderItem:
      type: object
      required: [sku, quantity]
      properties:
        sku:
          type: string
        quantity:
          type: integer
          minimum: 1
```

The moment this file is merged, the frontend team can run a mock server from it and stop pinging you on Slack. That's the whole trick.

Then the implementation follows the contract. DTOs are records, and the validation rules mirror the YAML:

```java
public record CreateOrderRequest(
    @NotBlank @Pattern(regexp = "^CUST-[0-9]{6,10}$") String customerId,
    String idempotencyKey,
    @NotEmpty @Valid List<OrderItem> items) {}

public record OrderItem(
    @NotBlank String sku,
    @NotNull @Min(1) Integer quantity) {}
```

```java
@RestController
@RequestMapping("/v1/orders")
@RequiredArgsConstructor
public class OrderController {

  private final OrderService orderService;

  @PostMapping
  public ResponseEntity<OrderResponse> createOrder(
      @Valid @RequestBody CreateOrderRequest request) {
    return ResponseEntity.status(HttpStatus.CREATED).body(orderService.createOrder(request));
  }
}
```

If the YAML says `minimum: 1` and the record says `@Min(0)`, one of them is lying. Code review should treat that like a failing test.

### Boot 4 note: Jackson 3 moved house

Spring Boot 4 ships Jackson 3, and Jackson 3 lives in a new package. The idempotency hash in the repo serializes the request, so this changed:

```java
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// JacksonException is unchecked in Jackson 3, so the try/catch is optional now
try {
  String json = objectMapper.writeValueAsString(request);
  return idempotencyService.computeRequestHash(json);
} catch (JacksonException e) {
  throw new IllegalStateException("Failed to serialize request", e);
}
```

Find-and-replace `com.fasterxml.jackson.databind` with `tools.jackson.databind` and most code compiles again. Annotations such as `@JsonProperty` keep their old package, which is either thoughtful or confusing, depending on your coffee level.

## Part 2: The event contract (Kafka + Avro)

REST is a conversation. Events are a broadcast, and you never know who's listening. That makes the schema even more important. `contracts/events/avro/OrderCreated.v1.avsc`:

```json
{
  "type": "record",
  "name": "OrderCreated",
  "namespace": "com.acme.events",
  "fields": [
    {"name": "eventId", "type": "string", "doc": "Unique ID for idempotent processing"},
    {"name": "occurredAt", "type": "string"},
    {"name": "orderId", "type": "string"},
    {"name": "customerId", "type": "string"},
    {"name": "items", "type": {"type": "array", "items": {
      "type": "record", "name": "OrderItem",
      "fields": [{"name": "sku", "type": "string"}, {"name": "quantity", "type": "int"}]
    }}}
  ]
}
```

The Avro Maven plugin turns it into Java classes on every build:

```xml
<plugin>
  <groupId>org.apache.avro</groupId>
  <artifactId>avro-maven-plugin</artifactId>
  <version>1.12.2</version>
  <executions>
    <execution>
      <phase>generate-sources</phase>
      <goals><goal>schema</goal></goals>
      <configuration>
        <sourceDirectory>${project.basedir}/contracts/events/avro</sourceDirectory>
        <outputDirectory>${project.build.directory}/generated-sources/avro</outputDirectory>
        <stringType>String</stringType>
      </configuration>
    </execution>
  </executions>
</plugin>
```

On Spring Boot 4, Kafka auto-configuration comes from its own starter, `spring-boot-starter-kafka` (plain `spring-kafka` on the classpath is no longer enough). With the starter in place, the serializers are pure configuration:

```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9092
    properties:
      schema.registry.url: http://localhost:8081
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: io.confluent.kafka.serializers.KafkaAvroSerializer
      acks: all
    consumer:
      group-id: orders-consumer
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: io.confluent.kafka.serializers.KafkaAvroDeserializer
      enable-auto-commit: false
      properties:
        specific.avro.reader: true
```

The publisher keys by `orderId`, so all events for one order land on the same partition, in order:

```java
@Component
@RequiredArgsConstructor
@Slf4j
public class OrderEventPublisher {

  private final KafkaTemplate<String, Object> kafkaTemplate;

  public void publishOrderCreated(OrderCreated event) {
    String key = event.getOrderId();
    kafkaTemplate.send(KafkaTopics.ORDER_CREATED_V1, key, event)
        .whenComplete((result, ex) -> {
          if (ex != null) {
            log.error("Failed to publish OrderCreated: orderId={}", key, ex);
          }
        });
  }
}
```

Kafka delivers at least once, so the consumer must be idempotent. The `eventId` from the contract is what makes that possible: check it, process, record it.

```java
@KafkaListener(topics = KafkaTopics.ORDER_CREATED_V1, groupId = "billing-service")
public void onOrderCreated(OrderCreated event) {
  if (processedEventRepository.existsByEventId(event.getEventId())) {
    return; // seen it, done it, got the invoice
  }
  billingService.createInvoice(event.getOrderId(), event.getCustomerId(), event.getItems());
  processedEventRepository.save(new ProcessedEventEntity(event.getEventId(), Instant.now()));
}
```

## Part 3: The database contract (Flyway)

The schema is a contract too, just one your future self signs. `V1__create_orders.sql`:

```sql
CREATE TABLE orders (
    id           VARCHAR(32) PRIMARY KEY,
    customer_id  VARCHAR(32) NOT NULL,
    status       VARCHAR(16) NOT NULL,
    created_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE processed_events (
    event_id      VARCHAR(255) PRIMARY KEY,
    processed_at  TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```

Changes ship as new migrations, never as edits to old ones. The repo's `V2` shows the expand, migrate, contract pattern for adding a column without breaking anyone still on the old code:

```sql
-- EXPAND: nullable first, so old writers keep working
ALTER TABLE orders ADD COLUMN source VARCHAR(32);

-- MIGRATE: backfill existing rows
UPDATE orders SET source = 'UNKNOWN' WHERE source IS NULL;

-- CONTRACT: in a later V3, once every producer sends it
-- ALTER TABLE orders ALTER COLUMN source SET NOT NULL;
```

**Boot 4 gotcha worth a sticky note:** Flyway auto-configuration also moved into its own module. With only `flyway-core` on the classpath, Spring Boot 4 doesn't run your migrations at startup. Add `spring-boot-starter-flyway`, keep the database driver module (`flyway-database-postgresql`), and set `ddl-auto: validate` so Hibernate checks the schema instead of quietly "fixing" it.

## Part 4: Make CI the bouncer

Contracts nobody checks are just documentation with ambition. Three gates keep them honest.

**REST: block breaking API changes.** On every pull request that touches `contracts/`, diff the spec against `main` with [oasdiff](https://github.com/oasdiff/oasdiff):

```yaml
name: Contract Validation
on:
  pull_request:
    paths: ['contracts/**']

jobs:
  openapi-breaking:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
        with:
          fetch-depth: 0
      - name: Fail on breaking API changes
        run: |
          git show origin/main:contracts/openapi/orders-api.v1.yaml > base.yaml
          docker run --rm -v "$PWD:/w" -w /w tufin/oasdiff \
            breaking base.yaml contracts/openapi/orders-api.v1.yaml --fail-on ERR
```

**Events: let the Schema Registry say no.** Set the subject's compatibility to `BACKWARD`, then test new schemas against it before they ship with the Confluent plugin (served from `https://packages.confluent.io/maven/`):

```xml
<plugin>
  <groupId>io.confluent</groupId>
  <artifactId>kafka-schema-registry-maven-plugin</artifactId>
  <version>8.4.1</version>
  <configuration>
    <schemaRegistryUrls>
      <param>http://schema-registry:8081</param>
    </schemaRegistryUrls>
    <subjects>
      <orders.order-created.v1-value>contracts/events/avro/OrderCreated.v1.avsc</orders.order-created.v1-value>
    </subjects>
  </configuration>
  <executions>
    <execution>
      <phase>test</phase>
      <goals><goal>test-compatibility</goal></goals>
    </execution>
  </executions>
</plugin>
```

**Database: fail fast.** `spring.flyway.validate-on-migrate: true` (the default) makes startup fail if someone edited an applied migration or hand-patched production. Annoying at 5 p.m., lifesaving at 5 a.m.

## What changed since the first version of this guide

If you followed the earlier write-up, here's the upgrade diff in one place:

| Then | Now |
| --- | --- |
| Java 21 | Java 25 LTS |
| Spring Boot 3.4 / 3.5 | Spring Boot 4.2 |
| `spring-boot-starter-web` | `spring-boot-starter-webmvc` |
| `spring-kafka` alone | `spring-boot-starter-kafka` |
| `flyway-core` alone | `spring-boot-starter-flyway` |
| Jackson 2 (`com.fasterxml`) | Jackson 3 (`tools.jackson`) |
| Testcontainers 1.x modules | Testcontainers 2 (`testcontainers-postgresql`, `testcontainers-kafka`) |
| springdoc 2.x | springdoc 3.x |
| Hand-written producer and consumer factories | `spring.kafka.*` properties |

None of this changes the pattern. It just stops your build from quietly ignoring half of it.

## The point

The contract is the synchronization point. Once the OpenAPI file, the Avro schema and the migrations are merged, the provider team builds the real thing, the consumer team builds against mocks and generated models, and CI makes sure nobody moves the goalposts. Integration day becomes a non-event, which is the best kind of event.

Try it on the next boundary you're about to argue about: write the YAML first, merge it, and see how long the "blocked" column on your board stays full.

**Examples repository:** [github.com/wallaceespindola/contract-first-integrations](https://github.com/wallaceespindola/contract-first-integrations)

---

Need more tech insights?<br>
Check out my GitHub, LinkedIn, and Speaker Deck.<br>
Happy coding!

Wallace Espindola, Solution Architect<br>
GitHub: [https://github.com/wallaceespindola/](https://github.com/wallaceespindola/)<br>
LinkedIn: [https://www.linkedin.com/in/wallaceespindola/](https://www.linkedin.com/in/wallaceespindola/)<br>
Speaker Deck: [https://speakerdeck.com/wallacese](https://speakerdeck.com/wallacese)
