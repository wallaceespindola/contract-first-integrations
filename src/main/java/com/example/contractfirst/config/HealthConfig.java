package com.example.contractfirst.config;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Custom health indicator that adds timestamp to health endpoint.
 *
 * <p>Required by Java Developer Agent specifications: All health responses must include timestamp
 * field.
 *
 * <p>Accessible at: /actuator/health
 *
 * @author Wallace Espindola
 */
@Component
public class HealthConfig implements HealthIndicator {

  @Override
  public Health health() {
    Map<String, Object> details = new HashMap<>();
    details.put("timestamp", Instant.now().toString());
    details.put("status", "UP");
    details.put("application", "contract-first-integrations");

    return Health.up().withDetails(details).build();
  }
}
