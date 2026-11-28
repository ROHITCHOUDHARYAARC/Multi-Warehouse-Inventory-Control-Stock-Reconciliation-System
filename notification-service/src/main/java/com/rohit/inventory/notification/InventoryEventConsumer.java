package com.rohit.inventory.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/** Choreography consumer: it receives a committed inventory fact without a synchronous Inventory call. */
@Component
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class InventoryEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(InventoryEventConsumer.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public InventoryEventConsumer(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @KafkaListener(topics = "${app.kafka.stock-topic:inventory.stock.changed.v1}")
    public void stockChanged(String payload) throws Exception {
        JsonNode event = mapper.readTree(payload);
        UUID eventId = UUID.fromString(event.required("eventId").asText());
        UUID warehouseId = UUID.fromString(event.required("warehouseId").asText());
        UUID productId = UUID.fromString(event.required("productId").asText());
        JsonNode zone = event.get("zoneId");
        UUID zoneId = zone == null || zone.isNull() ? null : UUID.fromString(zone.asText());
        BigDecimal available = event.required("availableQuantity").decimalValue();
        int inserted = jdbc.update("""
            INSERT INTO inventory_event_projection
                (event_id, occurred_at, operation, warehouse_id, zone_id, product_id, available_quantity, requires_attention)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (event_id) DO NOTHING
            """, eventId, Timestamp.from(Instant.parse(event.required("occurredAt").asText())),
            event.required("operation").asText(), warehouseId, zoneId, productId, available,
            available.signum() <= 0);
        if (inserted == 1) log.info("Stored stock event {} (attention required: {})", eventId, available.signum() <= 0);
    }
}
