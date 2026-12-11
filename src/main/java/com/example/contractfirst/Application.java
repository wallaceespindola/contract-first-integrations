package com.example.contractfirst;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.kafka.annotation.EnableKafka;

/**
 * Main Spring Boot application for contract-first integrations.
 *
 * <p>Demonstrates contract-first patterns with: - REST API (OpenAPI contracts) - Kafka Events (Avro
 * schemas) - Database (Flyway migrations)
 *
 * @author Wallace Espindola
 * @see <a href="https://github.com/wallaceespindola">GitHub</a>
 */
@SpringBootApplication
@EnableKafka
public class Application {

  public static void main(String[] args) {
    // Avro 1.12 refuses to (de)serialize classes outside its trusted list; trust the generated
    // event classes. Must be set before Avro's ClassSecurityValidator loads.
    System.setProperty("org.apache.avro.SERIALIZABLE_PACKAGES", "com.acme.events");
    SpringApplication.run(Application.class, args);
  }
}
