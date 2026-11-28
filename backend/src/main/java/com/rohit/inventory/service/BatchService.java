package com.rohit.inventory.service;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Called inside the stock transaction, after locking its inventory row. */
@Service
public class BatchService {
    private final JdbcTemplate jdbc;
    public BatchService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void receive(UUID warehouse, UUID zone, UUID product, BigDecimal quantity, UUID actor,
                        String referenceType, UUID referenceId) {
        if ("TRANSFER".equals(referenceType) && referenceId != null) {
            var lots = jdbc.queryForList("select * from transfer_batches where transfer_id=? and product_id=? order by id", referenceId, product);
            BigDecimal total = BigDecimal.ZERO;
            for (var lot : lots) {
                BigDecimal amount = (BigDecimal) lot.get("quantity");
                add(warehouse, zone, product, amount, actor, (String) lot.get("batch_number"), lot.get("expiry_date"));
                total = total.add(amount);
            }
            if (total.compareTo(quantity) != 0) throw new IllegalArgumentException("Transferred batches do not match received quantity");
        } else {
            add(warehouse, zone, product, quantity, actor, "STOCK-" + UUID.randomUUID(), null);
        }
    }

    private void add(UUID warehouse, UUID zone, UUID product, BigDecimal quantity, UUID actor, String number, Object expiry) {
        jdbc.update("insert into inventory_batches(warehouse_id,zone_id,product_id,batch_number,expiry_date,received_quantity,current_quantity,received_by) values (?,?,?,?,?,?,?,?)",
                warehouse, zone, product, number, expiry, quantity, quantity, actor);
    }

    public void consume(UUID warehouse, UUID zone, UUID product, BigDecimal quantity, BigDecimal before,
                        UUID actor, String referenceType, UUID referenceId) {
        // Existing stock predating V8 is explicitly labelled, with unknown expiry.
        BigDecimal tracked = jdbc.queryForObject("select coalesce(sum(current_quantity),0) from inventory_batches where warehouse_id=? and zone_id=? and product_id=?", BigDecimal.class, warehouse, zone, product);
        if (tracked.compareTo(before) > 0) throw new IllegalArgumentException("Batch quantities exceed stock; reconcile the batch records first");
        if (tracked.compareTo(before) < 0) add(warehouse, zone, product, before.subtract(tracked), actor, "OPENING-" + UUID.randomUUID(), null);
        BigDecimal remaining = quantity;
        var lots = jdbc.queryForList("select id,batch_number,expiry_date,current_quantity from inventory_batches where warehouse_id=? and zone_id=? and product_id=? and current_quantity>0 order by expiry_date asc nulls last,received_at,id for update", warehouse, zone, product);
        for (var lot : lots) {
            if (remaining.signum() <= 0) break;
            BigDecimal used = ((BigDecimal) lot.get("current_quantity")).min(remaining);
            jdbc.update("update inventory_batches set current_quantity=current_quantity-?,updated_at=current_timestamp where id=?", used, lot.get("id"));
            if ("TRANSFER".equals(referenceType) && referenceId != null) {
                jdbc.update("insert into transfer_batches(transfer_id,product_id,batch_number,expiry_date,quantity) values (?,?,?,?,?)", referenceId, product, lot.get("batch_number"), lot.get("expiry_date"), used);
            }
            remaining = remaining.subtract(used);
        }
        if (remaining.signum() > 0) throw new IllegalArgumentException("Insufficient batch quantity");
    }
}
