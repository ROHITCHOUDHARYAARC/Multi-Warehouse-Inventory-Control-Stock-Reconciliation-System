package com.rohit.inventory.service;

import com.rohit.inventory.exception.ResourceNotFoundException;
import com.rohit.inventory.dto.request.OperationsRequests.*;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OperationsWorkflowService {
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final BatchService batches;
    private static final RowMapper<Map<String, Object>> ROW = (rs, n) -> row(rs);

    public OperationsWorkflowService(JdbcTemplate jdbc, AuditService audit, BatchService batches) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.batches = batches;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> scan(String code, String email) {
        if (code == null || code.isBlank()) throw new IllegalArgumentException("Enter a barcode or SKU");
        List<Map<String, Object>> products = jdbc.query("""
                select id, sku, name, barcode, unit_of_measure as "unitOfMeasure", cost_price as "costPrice"
                from products where lower(sku)=lower(?) or lower(coalesce(barcode,''))=lower(?)
                """, ROW, code.trim(), code.trim());
        if (products.isEmpty()) throw new ResourceNotFoundException("No product matches that barcode or SKU");
        if (products.size() > 1) throw new IllegalArgumentException("Code matches multiple products; use an unambiguous SKU or barcode");
        Map<String, Object> product = products.get(0);
        UUID productId = uuid(product.get("id"));
        List<Map<String, Object>> stock = jdbc.query("""
                select i.id, i.warehouse_id as "warehouseId", w.code as "warehouseCode", w.name as "warehouseName",
                       i.zone_id as "zoneId", z.code as "zoneCode", i.on_hand_quantity as "onHandQuantity",
                       i.reserved_quantity as "reservedQuantity", i.available_quantity as "availableQuantity"
                from inventory i join warehouses w on w.id=i.warehouse_id join warehouse_zones z on z.id=i.zone_id
                where i.product_id=? order by w.code,z.code
                """, ROW, productId);
        stock.removeIf(item -> !canReadWarehouse(email, uuid(item.get("warehouseId"))));
        Map<String, Object> result = new LinkedHashMap<>(product);
        result.put("stock", stock);
        return result;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> report(String email) {
        List<Map<String, Object>> rows = jdbc.query("""
                select i.id, i.warehouse_id as "warehouseId", w.code as "warehouseCode", w.name as "warehouseName",
                       z.code as "zoneCode", p.id as "productId", p.sku, p.barcode, p.name as "productName",
                       i.on_hand_quantity as "onHand", i.reserved_quantity as "reserved", i.available_quantity as "available",
                       p.cost_price as "unitCost", (i.on_hand_quantity*p.cost_price) as "stockValue", i.updated_at as "updatedAt",
                       case when i.available_quantity=0 then 'OUT_OF_STOCK'
                            when i.available_quantity<=p.reorder_level then 'LOW_STOCK'
                            when p.maximum_stock>0 and i.available_quantity>p.maximum_stock then 'OVERSTOCK'
                            else 'NORMAL' end as status
                from inventory i join warehouses w on w.id=i.warehouse_id
                join warehouse_zones z on z.id=i.zone_id join products p on p.id=i.product_id
                order by w.code,p.sku,z.code
                """, ROW);
        rows.removeIf(item -> !canReadWarehouse(email, uuid(item.get("warehouseId"))));
        return rows;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> batches(int expiringWithinDays, String email) {
        if (expiringWithinDays < -1 || expiringWithinDays > 3650) throw new IllegalArgumentException("Expiry window must be -1 (all) or 0 to 3650 days");
        int days = expiringWithinDays;
        List<Map<String, Object>> rows = jdbc.query("""
                select b.id, b.warehouse_id as "warehouseId", w.code as "warehouseCode", w.name as "warehouseName",
                       b.zone_id as "zoneId", z.code as "zoneCode", b.product_id as "productId", p.sku,
                       p.name as "productName", p.barcode, b.batch_number as "batchNumber", b.expiry_date as "expiryDate",
                       b.received_quantity as "receivedQuantity", b.current_quantity as "currentQuantity",
                       (b.expiry_date-current_date) as "daysToExpiry", b.received_at as "receivedAt"
                from inventory_batches b join warehouses w on w.id=b.warehouse_id
                join warehouse_zones z on z.id=b.zone_id join products p on p.id=b.product_id
                where b.current_quantity>0 and (? = -1 or b.expiry_date is null or b.expiry_date<=current_date+(? * interval '1 day'))
                order by b.expiry_date nulls last,b.received_at
                """, ROW, days, days);
        rows.removeIf(item -> !canReadWarehouse(email, uuid(item.get("warehouseId"))));
        return rows;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> counts(String email) {
        List<Map<String, Object>> counts = jdbc.query("""
                select c.id,c.count_number as "countNumber",c.warehouse_id as "warehouseId",w.code as "warehouseCode",
                       w.name as "warehouseName",c.zone_id as "zoneId",z.code as "zoneCode",c.status,c.notes,
                       c.created_at as "createdAt",c.submitted_at as "submittedAt",c.approved_at as "approvedAt",
                       (select count(*) from stock_count_items ci where ci.stock_count_id=c.id) as "itemCount",
                       (select count(*) from stock_count_items ci where ci.stock_count_id=c.id and ci.physical_quantity is not null) as "countedItems",
                       (select count(*) from stock_count_items ci where ci.stock_count_id=c.id and ci.physical_quantity is not null and ci.physical_quantity<>ci.system_on_hand_quantity) as "varianceItems"
                from stock_counts c join warehouses w on w.id=c.warehouse_id left join warehouse_zones z on z.id=c.zone_id
                order by c.created_at desc
                """, ROW);
        counts.removeIf(item -> !canReadWarehouse(email, uuid(item.get("warehouseId"))));
        for (Map<String, Object> count : counts) count.put("items", countItems(uuid(count.get("id"))));
        return counts;
    }

    @Transactional
    public Map<String, Object> createCount(UUID warehouseId, UUID zoneId, String notes, String email) {
        requireWarehouseAccess(email, warehouseId);
        UUID actor = actorId(email);
        Map<String, Object> warehouse = one("select id,code,name from warehouses where id=? and status='ACTIVE'", warehouseId);
        if (zoneId != null) one("select id from warehouse_zones where id=? and warehouse_id=? and status='ACTIVE'", zoneId, warehouseId);
        String number = "SC-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        UUID countId = jdbc.queryForObject("""
                insert into stock_counts(count_number,warehouse_id,zone_id,status,created_by,started_at,notes)
                values (?,?,?,'COUNTING',?,current_timestamp,?) returning id
                """, UUID.class, number, warehouseId, zoneId, actor, notes);
        if (zoneId == null) {
            jdbc.update("""
                    insert into stock_count_items(stock_count_id,product_id,zone_id,system_on_hand_quantity,system_damaged_quantity,inventory_version)
                    select ?,product_id,zone_id,on_hand_quantity,damaged_quantity,version from inventory where warehouse_id=?
                    """, countId, warehouseId);
        } else {
            jdbc.update("""
                    insert into stock_count_items(stock_count_id,product_id,zone_id,system_on_hand_quantity,system_damaged_quantity,inventory_version)
                    select ?,product_id,zone_id,on_hand_quantity,damaged_quantity,version from inventory where warehouse_id=? and zone_id=?
                    """, countId, warehouseId, zoneId);
        }
        if (jdbc.queryForObject("select count(*) from stock_count_items where stock_count_id=?", Integer.class, countId) == 0) throw new IllegalArgumentException("No inventory lines exist at this location");
        audit.record(actor, "STOCK_COUNT_CREATED", "STOCK_COUNT", countId, Map.of("countNumber", number, "warehouseId", warehouseId));
        return countDetail(countId);
    }

    @Transactional
    public Map<String, Object> countItem(UUID countId, UUID itemId, BigDecimal physicalQuantity, String notes, String email) {
        if (physicalQuantity == null || physicalQuantity.signum() < 0) throw new IllegalArgumentException("Counted quantity cannot be negative");
        UUID actor = actorId(email);
        Map<String, Object> count = one("select id,warehouse_id,status from stock_counts where id=? for update", countId);
        requireWarehouseAccess(email, uuid(count.get("warehouse_id")));
        if (!"COUNTING".equals(count.get("status"))) throw new IllegalArgumentException("Only counts in COUNTING status can be edited");
        Map<String, Object> item = one("select id from stock_count_items where id=? and stock_count_id=?", itemId, countId);
        jdbc.update("update stock_count_items set physical_quantity=?,status='COUNTED',counted_by=?,counted_at=current_timestamp,notes=?,updated_at=current_timestamp where id=?", physicalQuantity, actor, notes, itemId);
        audit.record(actor, "STOCK_COUNT_ITEM_RECORDED", "STOCK_COUNT_ITEM", itemId, Map.of("physicalQuantity", physicalQuantity));
        return countDetail(countId);
    }

    @Transactional
    public Map<String, Object> submitCount(UUID countId, String email) {
        UUID actor = actorId(email);
        Map<String, Object> count = one("select id,warehouse_id,status,count_number from stock_counts where id=? for update", countId);
        requireWarehouseAccess(email, uuid(count.get("warehouse_id")));
        if (!"COUNTING".equals(count.get("status"))) throw new IllegalArgumentException("This count is not open for submission");
        Integer pending = jdbc.queryForObject("select count(*) from stock_count_items where stock_count_id=? and physical_quantity is null and status<>'EXCLUDED'", Integer.class, countId);
        if (pending != null && pending > 0) throw new IllegalArgumentException("Count every listed stock line before submitting");
        String number = "REC-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        UUID reconciliationId = jdbc.queryForObject("insert into reconciliations(reconciliation_number,stock_count_id,status) values (?,?,'UNDER_REVIEW') returning id", UUID.class, number, countId);
        jdbc.update("""
                insert into reconciliation_items(reconciliation_id,stock_count_item_id,product_id,system_quantity,physical_quantity,
                    variance_quantity,variance_percentage,unit_cost_snapshot,system_value,physical_value,value_difference,reason_code,reason_description)
                select ?,ci.id,ci.product_id,ci.system_on_hand_quantity,ci.physical_quantity,
                    ci.physical_quantity-ci.system_on_hand_quantity,
                    case when ci.system_on_hand_quantity=0 then null else ((ci.physical_quantity-ci.system_on_hand_quantity)/ci.system_on_hand_quantity)*100 end,
                    p.cost_price,ci.system_on_hand_quantity*p.cost_price,ci.physical_quantity*p.cost_price,
                    (ci.physical_quantity-ci.system_on_hand_quantity)*p.cost_price,'CYCLE_COUNT',ci.notes
                from stock_count_items ci join products p on p.id=ci.product_id
                where ci.stock_count_id=? and ci.physical_quantity<>ci.system_on_hand_quantity
                """, reconciliationId, countId);
        jdbc.update("update stock_counts set status='UNDER_REVIEW',submitted_at=current_timestamp,updated_at=current_timestamp where id=?", countId);
        audit.record(actor, "STOCK_COUNT_SUBMITTED", "RECONCILIATION", reconciliationId, Map.of("reconciliationNumber", number, "stockCountId", countId));
        return countDetail(countId);
    }

    @Transactional
    public Map<String, Object> approveCount(UUID countId, String email) {
        UUID actor = actorId(email);
        Map<String, Object> count = one("select id,warehouse_id,status,count_number from stock_counts where id=? for update", countId);
        requireWarehouseAccess(email, uuid(count.get("warehouse_id")));
        if (!"UNDER_REVIEW".equals(count.get("status"))) throw new IllegalArgumentException("Only a submitted count can be approved");
        // Lock and validate every snapshot, including lines with no variance.
        var snapshots = jdbc.queryForList("select ci.inventory_version,i.version,p.sku from stock_count_items ci join inventory i on i.product_id=ci.product_id and i.zone_id=ci.zone_id and i.warehouse_id=? join products p on p.id=ci.product_id where ci.stock_count_id=? order by i.id for update of i", count.get("warehouse_id"), countId);
        for (var snapshot : snapshots) {
            if (!snapshot.get("inventory_version").equals(snapshot.get("version"))) throw new IllegalArgumentException("Stock changed for SKU " + snapshot.get("sku") + "; reject this count and start a fresh count");
        }
        UUID reconciliationId = jdbc.queryForObject("select id from reconciliations where stock_count_id=? for update", UUID.class, countId);
        List<Map<String, Object>> items = jdbc.query("""
                select ri.id as "reconciliationItemId",ri.product_id as "productId",ci.zone_id as "zoneId",
                       ci.system_on_hand_quantity as "systemQuantity",ci.physical_quantity as "physicalQuantity",
                       (ci.physical_quantity-ci.system_on_hand_quantity) as delta,p.sku
                from reconciliation_items ri join stock_count_items ci on ci.id=ri.stock_count_item_id
                join products p on p.id=ri.product_id where ri.reconciliation_id=? for update of ri,ci
                """, ROW, reconciliationId);
        for (Map<String, Object> item : items) {
            BigDecimal before = decimal(item.get("systemQuantity"));
            BigDecimal physical = decimal(item.get("physicalQuantity"));
            UUID productId = uuid(item.get("productId"));
            UUID zoneId = uuid(item.get("zoneId"));
            UUID warehouseId = uuid(count.get("warehouse_id"));
            Map<String, Object> current = one("select on_hand_quantity as current_quantity,reserved_quantity as reserved_quantity from inventory where warehouse_id=? and zone_id=? and product_id=? for update", warehouseId, zoneId, productId);
            BigDecimal actualBefore = decimal(current.get("current_quantity"));
            if (actualBefore.compareTo(before) != 0) throw new IllegalArgumentException("Inventory changed after this count started for SKU " + item.get("sku") + "; recount this line before approval");
            BigDecimal reserved = decimal(current.get("reserved_quantity"));
            if (reserved != null && reserved.compareTo(physical) > 0) throw new IllegalArgumentException("Counted quantity is below reserved stock for SKU " + item.get("sku"));
            BigDecimal delta = physical.subtract(before);
            UUID adjustmentId = jdbc.queryForObject("""
                    insert into inventory_adjustments(adjustment_number,reconciliation_item_id,warehouse_id,zone_id,product_id,
                        adjustment_type,status,quantity_delta,previous_on_hand_quantity,resulting_on_hand_quantity,reason,requested_by,approved_by,applied_by,approved_at,applied_at)
                    values (?,?,?, ?,?,'RECONCILIATION','APPLIED',?,?,?, ?,?,?,?,current_timestamp,current_timestamp) returning id
                    """, UUID.class, "ADJ-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase(Locale.ROOT),
                    uuid(item.get("reconciliationItemId")), warehouseId, zoneId, productId, delta, before, physical,
                    "Approved stock count " + count.get("count_number"), actor, actor, actor);
            jdbc.update("update inventory set on_hand_quantity=?,version=version+1,updated_at=current_timestamp where warehouse_id=? and zone_id=? and product_id=?", physical, warehouseId, zoneId, productId);
            if (delta.signum() < 0) batches.consume(warehouseId, zoneId, productId, delta.abs(), before, actor, "RECONCILIATION", reconciliationId);
            if (delta.signum() > 0) jdbc.update("insert into inventory_batches(warehouse_id,zone_id,product_id,batch_number,received_quantity,current_quantity,received_by) values (?,?,?,?,?,?,?)", warehouseId, zoneId, productId, "COUNT-" + adjustmentId.toString().substring(0, 12).toUpperCase(Locale.ROOT), delta, delta, actor);
            jdbc.update("""
                    insert into inventory_transactions(warehouse_id,zone_id,product_id,transaction_type,quantity_delta,
                        previous_on_hand_quantity,resulting_on_hand_quantity,previous_reserved_quantity,resulting_reserved_quantity,
                        reference_type,reference_id,reason,performed_by)
                    values (?,?,?,?,?,?,?,?,?,'RECONCILIATION',?,?,?)
                    """, warehouseId, zoneId, productId, delta.signum() >= 0 ? "ADJUSTMENT_IN" : "ADJUSTMENT_OUT", delta,
                    before, physical, reserved == null ? BigDecimal.ZERO : reserved, reserved == null ? BigDecimal.ZERO : reserved,
                    reconciliationId, "Approved stock count " + count.get("count_number"), actor);
            jdbc.update("update reconciliation_items set status='ADJUSTED',reviewer_note=? where id=?", "Applied adjustment " + adjustmentId, item.get("reconciliationItemId"));
        }
        jdbc.update("update reconciliations set status='ADJUSTED',approved_by=?,approved_at=current_timestamp,updated_at=current_timestamp where id=?", actor, reconciliationId);
        jdbc.update("update stock_counts set status='ADJUSTED',approved_by=?,approved_at=current_timestamp,updated_at=current_timestamp where id=?", actor, countId);
        audit.record(actor, "RECONCILIATION_APPROVED", "RECONCILIATION", reconciliationId, Map.of("stockCountId", countId, "adjustedItems", items.size(), "warehouseId", uuid(count.get("warehouse_id"))));
        return countDetail(countId);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> purchaseOrders(String email) {
        List<Map<String, Object>> orders = jdbc.query("""
                select po.id,po.po_number as "poNumber",po.status,po.notes,po.ordered_at as "orderedAt",
                       po.supplier_id as "supplierId",s.name as "supplierName",po.warehouse_id as "warehouseId",
                       w.code as "warehouseCode",w.name as "warehouseName",
                       coalesce(sum(pi.ordered_quantity),0) as "orderedUnits",coalesce(sum(pi.received_quantity),0) as "receivedUnits"
                from purchase_orders po join suppliers s on s.id=po.supplier_id join warehouses w on w.id=po.warehouse_id
                left join purchase_order_items pi on pi.purchase_order_id=po.id
                group by po.id,s.name,w.code,w.name order by po.ordered_at desc
                """, ROW);
        orders.removeIf(item -> !canReadWarehouse(email, uuid(item.get("warehouseId"))));
        for (Map<String, Object> order : orders) order.put("items", orderItems(uuid(order.get("id"))));
        return orders;
    }

    @Transactional
    public Map<String, Object> createPurchaseOrder(PurchaseOrder request, String email) {
        UUID supplierId = request.supplierId();
        UUID warehouseId = request.warehouseId();
        requireWarehouseAccess(email, warehouseId);
        one("select id from suppliers where id=? and status='ACTIVE'", supplierId);
        List<PurchaseLine> items = request.items();
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Add at least one product line");
        UUID actor = actorId(email);
        String number = "PO-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        UUID orderId = jdbc.queryForObject("insert into purchase_orders(po_number,supplier_id,warehouse_id,status,notes,created_by) values (?,?,?,'ORDERED',?,?) returning id", UUID.class, number, supplierId, warehouseId, request.notes(), actor);
        for (PurchaseLine item : items) {
            UUID productId = item.productId();
            UUID zoneId = item.zoneId();
            one("select id from products where id=? and status='ACTIVE'", productId);
            one("select id from warehouse_zones where id=? and warehouse_id=? and status='ACTIVE'", zoneId, warehouseId);
            BigDecimal quantity = item.quantity();
            BigDecimal unitCost = item.unitCost();
            jdbc.update("insert into purchase_order_items(purchase_order_id,product_id,zone_id,ordered_quantity,unit_cost) values (?,?,?,?,?)", orderId, productId, zoneId, quantity, unitCost);
        }
        audit.record(actor, "PURCHASE_ORDER_CREATED", "PURCHASE_ORDER", orderId, Map.of("poNumber", number, "warehouseId", warehouseId));
        return orderDetail(orderId, email);
    }

    @Transactional
    public Map<String, Object> receivePurchaseOrderItem(UUID itemId, Receipt request, String email) {
        UUID actor = actorId(email);
        Map<String, Object> item = one("""
                select pi.id,pi.purchase_order_id as "orderId",pi.product_id as "productId",pi.zone_id as "zoneId",
                       pi.ordered_quantity as "orderedQuantity",pi.received_quantity as "receivedQuantity",pi.unit_cost as "unitCost",
                       po.warehouse_id as "warehouseId",po.po_number as "poNumber",po.status as "orderStatus"
                from purchase_order_items pi join purchase_orders po on po.id=pi.purchase_order_id where pi.id=? for update of pi,po
                """, itemId);
        UUID warehouseId = uuid(item.get("warehouseId"));
        requireWarehouseAccess(email, warehouseId);
        var previous = jdbc.queryForList("select purchase_order_item_id,received_quantity,batch_number,expiry_date from inventory_batches where receipt_request_id=?", request.requestId());
        if (!previous.isEmpty()) {
            var receipt = previous.get(0);
            String priorExpiry = receipt.get("expiry_date") == null ? null : receipt.get("expiry_date").toString();
            if (!itemId.equals(receipt.get("purchase_order_item_id")) || request.quantity().compareTo((BigDecimal) receipt.get("received_quantity")) != 0 || !request.batchNumber().trim().equals(receipt.get("batch_number")) || !Objects.equals(priorExpiry, request.expiryDate() == null ? null : request.expiryDate().toString())) throw new IllegalArgumentException("Receipt request ID has already been used for different receipt details");
            return orderDetail(uuid(item.get("orderId")), email);
        }
        if ("RECEIVED".equals(item.get("orderStatus")) || "CANCELLED".equals(item.get("orderStatus"))) throw new IllegalArgumentException("This purchase order is closed");
        BigDecimal quantity = request.quantity();
        BigDecimal remaining = decimal(item.get("orderedQuantity")).subtract(decimal(item.get("receivedQuantity")));
        if (quantity.compareTo(remaining) > 0) throw new IllegalArgumentException("Receipt quantity exceeds the outstanding order quantity");
        String batchNumber = request.batchNumber().trim();
        if (batchNumber == null || batchNumber.isBlank()) throw new IllegalArgumentException("Batch number is required");
        LocalDate expiry = request.expiryDate();
        if (expiry != null && expiry.isBefore(LocalDate.now())) throw new IllegalArgumentException("Expiry date cannot be in the past");

        UUID productId = uuid(item.get("productId"));
        UUID zoneId = uuid(item.get("zoneId"));
        one("select id from warehouses where id=? and status='ACTIVE'", warehouseId);
        one("select id from warehouse_zones where id=? and warehouse_id=? and status='ACTIVE'", zoneId, warehouseId);
        one("select id from products where id=? and status='ACTIVE'", productId);
        // Ensure the row exists before locking; concurrent first receipts serialize here.
        jdbc.update("insert into inventory(warehouse_id,zone_id,product_id) values (?,?,?) on conflict(warehouse_id,zone_id,product_id) do nothing", warehouseId, zoneId, productId);
        var stock = one("select on_hand_quantity,reserved_quantity from inventory where warehouse_id=? and zone_id=? and product_id=? for update", warehouseId, zoneId, productId);
        BigDecimal before = decimal(stock.get("on_hand_quantity"));
        BigDecimal reserved = decimal(stock.get("reserved_quantity"));
        BigDecimal after = before.add(quantity);
        jdbc.update("update inventory set on_hand_quantity=?,version=version+1,updated_at=current_timestamp where warehouse_id=? and zone_id=? and product_id=?", after, warehouseId, zoneId, productId);
        UUID batchId = jdbc.queryForObject("""
                insert into inventory_batches(warehouse_id,zone_id,product_id,purchase_order_item_id,batch_number,expiry_date,
                    received_quantity,current_quantity,received_by,receipt_request_id)
                values (?,?,?,?,?,?,?,?,?,?) returning id
                """, UUID.class, warehouseId, zoneId, productId, itemId, batchNumber, expiry, quantity, quantity, actor, request.requestId());
        jdbc.update("update purchase_order_items set received_quantity=received_quantity+?,updated_at=current_timestamp where id=?", quantity, itemId);
        jdbc.update("""
                insert into inventory_transactions(warehouse_id,zone_id,product_id,transaction_type,quantity_delta,
                    previous_on_hand_quantity,resulting_on_hand_quantity,previous_reserved_quantity,resulting_reserved_quantity,
                    reference_type,reference_id,reason,performed_by)
                values (?,?,?,'STOCK_IN',?,?,?,?,?,'PURCHASE_ORDER',?,?,?)
                """, warehouseId, zoneId, productId, quantity, before, after, reserved, reserved, uuid(item.get("orderId")),
                "Receipt for " + item.get("poNumber") + " · batch " + batchNumber, actor);
        Integer outstanding = jdbc.queryForObject("select count(*) from purchase_order_items where purchase_order_id=? and received_quantity<ordered_quantity", Integer.class, item.get("orderId"));
        Integer received = jdbc.queryForObject("select count(*) from purchase_order_items where purchase_order_id=? and received_quantity>0", Integer.class, item.get("orderId"));
        String status = outstanding == 0 ? "RECEIVED" : received > 0 ? "PARTIALLY_RECEIVED" : "ORDERED";
        jdbc.update("update purchase_orders set status=?,updated_at=current_timestamp where id=?", status, item.get("orderId"));
        audit.record(actor, "PURCHASE_ORDER_RECEIVED", "INVENTORY_BATCH", batchId, Map.of("purchaseOrder", item.get("poNumber"), "quantity", quantity, "batchNumber", batchNumber, "warehouseId", warehouseId, "productId", productId));
        return orderDetail(uuid(item.get("orderId")), email);
    }

    private Map<String, Object> countDetail(UUID countId) {
        Map<String, Object> result = one("""
                select c.id,c.count_number as "countNumber",c.warehouse_id as "warehouseId",w.code as "warehouseCode",
                       w.name as "warehouseName",c.zone_id as "zoneId",z.code as "zoneCode",c.status,c.notes,
                       c.created_at as "createdAt",c.submitted_at as "submittedAt",c.approved_at as "approvedAt"
                from stock_counts c join warehouses w on w.id=c.warehouse_id left join warehouse_zones z on z.id=c.zone_id where c.id=?
                """, countId);
        result.put("items", countItems(countId));
        return result;
    }

    private List<Map<String, Object>> countItems(UUID countId) {
        return jdbc.query("""
                select ci.id,ci.product_id as "productId",p.sku, p.barcode,p.name as "productName",ci.zone_id as "zoneId",
                       z.code as "zoneCode",ci.system_on_hand_quantity as "systemQuantity",ci.physical_quantity as "physicalQuantity",
                       ci.variance_quantity as variance,ci.status,ci.notes
                from stock_count_items ci join products p on p.id=ci.product_id join warehouse_zones z on z.id=ci.zone_id
                where ci.stock_count_id=? order by z.code,p.sku
                """, ROW, countId);
    }

    private List<Map<String, Object>> orderItems(UUID orderId) {
        return jdbc.query("""
                select pi.id,pi.product_id as "productId",p.sku,p.barcode,p.name as "productName",pi.zone_id as "zoneId",
                       z.code as "zoneCode",pi.ordered_quantity as "orderedQuantity",pi.received_quantity as "receivedQuantity",
                       (pi.ordered_quantity-pi.received_quantity) as remaining,pi.unit_cost as "unitCost"
                from purchase_order_items pi join products p on p.id=pi.product_id join warehouse_zones z on z.id=pi.zone_id
                where pi.purchase_order_id=? order by p.sku
                """, ROW, orderId);
    }

    private Map<String, Object> orderDetail(UUID orderId, String email) {
        Map<String, Object> result = one("""
                select po.id,po.po_number as "poNumber",po.status,po.notes,po.ordered_at as "orderedAt",
                       po.supplier_id as "supplierId",s.name as "supplierName",po.warehouse_id as "warehouseId",
                       w.code as "warehouseCode",w.name as "warehouseName"
                from purchase_orders po join suppliers s on s.id=po.supplier_id join warehouses w on w.id=po.warehouse_id where po.id=?
                """, orderId);
        requireWarehouseAccess(email, uuid(result.get("warehouseId")));
        result.put("items", orderItems(orderId));
        return result;
    }

    private boolean canReadWarehouse(String email, UUID warehouseId) {
        Boolean privileged = jdbc.queryForObject("""
                select exists(select 1 from user_roles ur join roles r on r.id=ur.role_id join users u on u.id=ur.user_id
                    where u.email=? and r.code in ('ADMIN','INVENTORY_MANAGER'))
                """, Boolean.class, email);
        if (Boolean.TRUE.equals(privileged)) return true;
        Integer assigned = jdbc.queryForObject("select count(*) from user_warehouses uw join users u on u.id=uw.user_id where u.email=? and uw.warehouse_id=?", Integer.class, email, warehouseId);
        return assigned != null && assigned > 0;
    }

    private void requireWarehouseAccess(String email, UUID warehouseId) {
        if (!canReadWarehouse(email, warehouseId)) throw new AccessDeniedException("Warehouse is not assigned to this user");
    }

    private UUID actorId(String email) {
        UUID actor = jdbc.query("select id from users where email=?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null, email);
        if (actor == null) throw new ResourceNotFoundException("User not found");
        return actor;
    }

    private Map<String, Object> one(String sql, Object... args) {
        List<Map<String, Object>> result = jdbc.query(sql, ROW, args);
        if (result.isEmpty()) throw new ResourceNotFoundException("Requested operational record was not found");
        return result.get(0);
    }

    private static Map<String, Object> row(ResultSet rs) throws SQLException {
        var meta = rs.getMetaData();
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 1; i <= meta.getColumnCount(); i++) result.put(meta.getColumnLabel(i), rs.getObject(i));
        return result;
    }

    private static UUID uuid(Object value) {
        if (value == null) throw new IllegalArgumentException("Required identifier is missing");
        return value instanceof UUID id ? id : UUID.fromString(value.toString());
    }

    private static BigDecimal decimal(Object value) {
        if (value instanceof BigDecimal amount) return amount;
        if (value == null) return BigDecimal.ZERO;
        return new BigDecimal(value.toString());
    }

    private static BigDecimal positive(Object value, String message) {
        BigDecimal amount = decimal(value);
        if (amount.signum() <= 0) throw new IllegalArgumentException(message);
        return amount;
    }

    private static BigDecimal nonNegative(Object value, String message) {
        BigDecimal amount = decimal(value);
        if (amount.signum() < 0) throw new IllegalArgumentException(message);
        return amount;
    }

    @Transactional
    public Map<String, Object> rejectCount(UUID countId, String notes, String email) {
        var count = one("select warehouse_id,status from stock_counts where id=? for update", countId);
        requireWarehouseAccess(email, uuid(count.get("warehouse_id")));
        if (!"UNDER_REVIEW".equals(count.get("status"))) throw new IllegalArgumentException("Only a submitted count can be rejected");
        UUID actor = actorId(email);
        jdbc.update("update reconciliations set status='REJECTED',reviewed_by=?,reviewed_at=current_timestamp,remarks=?,updated_at=current_timestamp where stock_count_id=?", actor, notes, countId);
        jdbc.update("update reconciliation_items set status='REJECTED',reviewer_note=? where reconciliation_id=(select id from reconciliations where stock_count_id=?)", notes, countId);
        jdbc.update("update stock_counts set status='REJECTED',updated_at=current_timestamp where id=?", countId);
        audit.record(actor,"RECONCILIATION_REJECTED","STOCK_COUNT",countId,Map.of("notes",notes));
        return countDetail(countId);
    }

    private static String string(Object value) { return value == null ? null : value.toString().trim(); }
}
