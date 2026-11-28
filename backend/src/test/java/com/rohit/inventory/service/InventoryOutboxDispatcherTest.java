package com.rohit.inventory.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class InventoryOutboxDispatcherTest {
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void check(boolean brokerSucceeds) throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        KafkaTemplate<String, JsonNode> kafka = mock(KafkaTemplate.class);
        TransactionTemplate tx = mock(TransactionTemplate.class);
        UUID event = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        ResultSet result = mock(ResultSet.class);
        when(result.getObject(1, UUID.class)).thenReturn(event);
        when(result.getObject(2, UUID.class)).thenReturn(product);
        when(result.getString(3)).thenReturn("{\"eventId\":\"" + event + "\"}");
        when(jdbc.query(anyString(), any(RowMapper.class))).thenAnswer(invocation -> {
            RowMapper mapper = invocation.getArgument(1);
            return List.of(mapper.mapRow(result, 0));
        }).thenReturn(List.of());
        when(tx.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<Boolean> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });
        CompletableFuture<SendResult<String, JsonNode>> future = new CompletableFuture<>();
        if (brokerSucceeds) future.complete(null);
        else future.completeExceptionally(new IllegalStateException("broker unavailable"));
        when(kafka.send(anyString(), anyString(), any(JsonNode.class))).thenReturn(future);

        new InventoryOutboxDispatcher(jdbc, new ObjectMapper(), kafka, tx, "stock-events").publishPending();

        verify(kafka).send(eq("stock-events"), eq(product.toString()), any(JsonNode.class));
        if (brokerSucceeds) verify(jdbc).update(contains("published_at"), eq(event));
        else verify(jdbc, never()).update(contains("published_at"), any(UUID.class));
    }

    @Test void marksAcknowledgedEventPublished() throws Exception { check(true); }
    @Test void leavesFailedEventPendingForRetry() throws Exception { check(false); }
}
