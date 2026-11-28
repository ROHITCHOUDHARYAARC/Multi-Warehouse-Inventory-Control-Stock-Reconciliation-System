package com.rohit.inventory.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Component;

/** Records the event in the same transaction as the stock change. */
@Component
public class InventoryEventPublisher {
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final boolean enabled;

    public InventoryEventPublisher(JdbcTemplate jdbc, ObjectMapper mapper,
            @Value("${app.events.kafka-enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.enabled = enabled;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void stockChanged(String operation, UUID warehouseId, UUID zoneId, UUID productId,
            BigDecimal onHand, BigDecimal reserved) {
        if (!enabled) return;
        InventoryStockChanged event = new InventoryStockChanged(UUID.randomUUID(), Instant.now(), operation,
                warehouseId, zoneId, productId, onHand, reserved, onHand.subtract(reserved));
        try {
            jdbc.update("INSERT INTO inventory_event_outbox (event_id, product_id, payload) VALUES (?, ?, CAST(? AS jsonb))",
                event.eventId(), productId, mapper.writeValueAsString(event));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot serialize inventory event", ex);
        }
    }

    public record InventoryStockChanged(UUID eventId, Instant occurredAt, String operation,
            UUID warehouseId, UUID zoneId, UUID productId, BigDecimal onHandQuantity,
            BigDecimal reservedQuantity, BigDecimal availableQuantity) {}
}
