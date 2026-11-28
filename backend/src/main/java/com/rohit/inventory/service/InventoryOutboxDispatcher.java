package com.rohit.inventory.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

/** Each replica claims pending events under a database lock and retries failures. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.events.kafka-enabled", havingValue = "true")
public class InventoryOutboxDispatcher {
    private static final Logger log = LoggerFactory.getLogger(InventoryOutboxDispatcher.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final KafkaTemplate<String, JsonNode> kafka;
    private final TransactionTemplate transactions;
    private final String topic;

    public InventoryOutboxDispatcher(JdbcTemplate jdbc, ObjectMapper mapper,
            KafkaTemplate<String, JsonNode> kafka, TransactionTemplate transactions,
            @Value("${app.events.stock-topic:inventory.stock.changed.v1}") String topic) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.kafka = kafka;
        this.transactions = transactions;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${app.events.outbox-poll-ms:5000}")
    public void publishPending() {
        for (int i = 0; i < 20; i++) {
            try {
                Boolean sent = transactions.execute(status -> publishOne());
                if (!Boolean.TRUE.equals(sent)) return;
            } catch (RuntimeException ex) {
                log.warn("Stock event remains in the outbox for retry: {}", ex.getMessage());
                return;
            }
        }
    }

    private boolean publishOne() {
        var rows = jdbc.query("""
            SELECT event_id, product_id, payload::text FROM inventory_event_outbox
            WHERE published_at IS NULL ORDER BY created_at, event_id
            FOR UPDATE SKIP LOCKED LIMIT 1
            """, (rs, row) -> new PendingEvent(rs.getObject(1, UUID.class),
                    rs.getObject(2, UUID.class), rs.getString(3)));
        if (rows.isEmpty()) return false;
        PendingEvent event = rows.get(0);
        try {
            kafka.send(topic, event.productId().toString(), mapper.readTree(event.payload()))
                .get(10, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing stock event", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not publish stock event", ex);
        }
        jdbc.update("UPDATE inventory_event_outbox SET published_at = CURRENT_TIMESTAMP WHERE event_id = ?", event.id());
        return true;
    }

    private record PendingEvent(UUID id, UUID productId, String payload) { }
}
