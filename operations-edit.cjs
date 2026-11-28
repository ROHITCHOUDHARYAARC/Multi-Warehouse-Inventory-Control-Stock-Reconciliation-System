const fs=require('fs');
const root='backend/src/main/java/com/rohit/inventory/';
function edit(path, fn){const old=fs.readFileSync(path,'utf8');fs.writeFileSync(path,fn(old));}
edit(root+'controller/OperationsWorkflowController.java',s=>{
 s=s.replace('import java.math.BigDecimal;', 'import jakarta.validation.Valid;\nimport com.rohit.inventory.dto.request.OperationsRequests.*;');
 const a=s.indexOf('    public ApiResponse<Map<String, Object>> createCount('), b=s.indexOf('\n    @PutMapping',a);
 s=s.slice(0,a)+`    public ApiResponse<Map<String, Object>> createCount(@Valid @RequestBody Count request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Stock count created successfully", service.createCount(request.warehouseId(), request.zoneId(), request.notes(), user.getUsername()));
    }
`+s.slice(b);
 const c=s.indexOf('    public ApiResponse<Map<String, Object>> countItem('),d=s.indexOf('\n    @PostMapping',c);
 s=s.slice(0,c)+`    public ApiResponse<Map<String, Object>> countItem(@PathVariable UUID countId, @PathVariable UUID itemId,
            @Valid @RequestBody CountItem request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Counted quantity saved successfully", service.countItem(countId, itemId, request.physicalQuantity(), request.notes(), user.getUsername()));
    }

    @PostMapping("/counts/{countId}/reject")
    @PreAuthorize("hasAuthority('RECONCILIATION_APPROVE')")
    public ApiResponse<Map<String, Object>> rejectCount(@PathVariable UUID countId, @Valid @RequestBody Review request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Count rejected; start a fresh count to recount current stock", service.rejectCount(countId, request.notes(), user.getUsername()));
    }
`+s.slice(d);
 s=s.replace('createPurchaseOrder(@RequestBody Map<String, Object> request','createPurchaseOrder(@Valid @RequestBody PurchaseOrder request');
 s=s.replace('@PathVariable UUID itemId, @RequestBody Map<String, Object> request','@PathVariable UUID itemId, @Valid @RequestBody Receipt request');
 return s;
});
edit(root+'service/OperationsWorkflowService.java',s=>{
 s=s.replace('import com.rohit.inventory.exception.ResourceNotFoundException;', 'import com.rohit.inventory.exception.ResourceNotFoundException;\nimport com.rohit.inventory.dto.request.OperationsRequests.*;');
 s=s.replace('private final AuditService audit;', 'private final AuditService audit;\n    private final BatchService batches;');
 s=s.replace('OperationsWorkflowService(JdbcTemplate jdbc, AuditService audit)', 'OperationsWorkflowService(JdbcTemplate jdbc, AuditService audit, BatchService batches)');
 s=s.replace('this.audit = audit;', 'this.audit = audit;\n        this.batches = batches;');
 s=s.replace('Map<String, Object> product = products.get(0);', 'if (products.size() > 1) throw new IllegalArgumentException("Code matches multiple products; use an unambiguous SKU or barcode");\n        Map<String, Object> product = products.get(0);');
 s=s.replace('int days = Math.max(0, Math.min(expiringWithinDays, 3650));', 'if (expiringWithinDays < -1 || expiringWithinDays > 3650) throw new IllegalArgumentException("Expiry window must be -1 (all) or 0 to 3650 days");\n        int days = expiringWithinDays;');
 s=s.replace('and (b.expiry_date is null or b.expiry_date<=current_date+', 'and (? = -1 or b.expiry_date is null or b.expiry_date<=current_date+');
 s=s.replace('""", ROW, days);','""", ROW, days, days);');
 s=s.replace('where id=?", warehouseId);','where id=? and status=\'ACTIVE\'", warehouseId);');
 s=s.replaceAll('where id=? and warehouse_id=?", zoneId, warehouseId);','where id=? and warehouse_id=? and status=\'ACTIVE\'", zoneId, warehouseId);');
 s=s.replaceAll('system_on_hand_quantity,system_damaged_quantity)', 'system_on_hand_quantity,system_damaged_quantity,inventory_version)');
 s=s.replaceAll('select ?,product_id,zone_id,on_hand_quantity,damaged_quantity from inventory', 'select ?,product_id,zone_id,on_hand_quantity,damaged_quantity,version from inventory');
 s=s.replace('audit.record(actor, "STOCK_COUNT_CREATED"', 'if (jdbc.queryForObject("select count(*) from stock_count_items where stock_count_id=?", Integer.class, countId) == 0) throw new IllegalArgumentException("No inventory lines exist at this location");\n        audit.record(actor, "STOCK_COUNT_CREATED"');
 const approveAt=s.indexOf('    @Transactional\n    public Map<String, Object> approveCount');
 s=s.slice(0,approveAt)+`    @Transactional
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

`+s.slice(approveAt);
 s=s.replace('UUID reconciliationId = jdbc.queryForObject("select id from reconciliations', `// Lock and validate every snapshot, including lines with no variance.
        var snapshots = jdbc.queryForList("select ci.inventory_version,i.version,p.sku from stock_count_items ci join inventory i on i.product_id=ci.product_id and i.zone_id=ci.zone_id and i.warehouse_id=? join products p on p.id=ci.product_id where ci.stock_count_id=? order by i.id for update of i", count.get("warehouse_id"), countId);
        for (var snapshot : snapshots) {
            if (!snapshot.get("inventory_version").equals(snapshot.get("version"))) throw new IllegalArgumentException("Stock changed for SKU " + snapshot.get("sku") + "; reject this count and start a fresh count");
        }
        UUID reconciliationId = jdbc.queryForObject("select id from reconciliations`);
 s=s.replace('set on_hand_quantity=?,updated_at=current_timestamp where warehouse_id', 'set on_hand_quantity=?,version=version+1,updated_at=current_timestamp where warehouse_id');
 s=s.replace('consumeTrackedBatches(warehouseId, zoneId, productId, delta.abs())','batches.consume(warehouseId, zoneId, productId, delta.abs(), before, actor, "RECONCILIATION", reconciliationId)');
 s=s.replace('"adjustedItems", items.size())','"adjustedItems", items.size(), "warehouseId", uuid(count.get("warehouse_id")))');
 s=s.replace('createPurchaseOrder(Map<String, Object> request','createPurchaseOrder(PurchaseOrder request');
 s=s.replace('receivePurchaseOrderItem(UUID itemId, Map<String, Object> request','receivePurchaseOrderItem(UUID itemId, Receipt request');
 s=s.replace('uuid(request.get("supplierId"))','request.supplierId()').replace('uuid(request.get("warehouseId"))','request.warehouseId()');
 s=s.replace('Object rawItems = request.get("items");\n        if (!(rawItems instanceof List<?> items) || items.isEmpty())', 'var items = request.items();\n        if (items == null || items.isEmpty())');
 s=s.replace('string(request.get("notes"))','request.notes()');
 s=s.replace('for (Object raw : items) {\n            if (!(raw instanceof Map<?, ?> item)) throw new IllegalArgumentException("Invalid purchase order line");','for (var item : items) {');
 s=s.replace('UUID productId = uuid(item.get("productId"));\n            UUID zoneId = uuid(item.get("zoneId"));\n            Map<String, Object> product', 'UUID productId = item.productId();\n            UUID zoneId = item.zoneId();\n            Map<String, Object> product');
 s=s.replace('positive(item.get("quantity"), "Ordered quantity must be greater than zero")','item.quantity()').replace('nonNegative(item.get("unitCost"), "Unit cost cannot be negative")','item.unitCost()');
 s=s.replace('positive(request.get("quantity"), "Receipt quantity must be greater than zero")','request.quantity()').replace('string(request.get("batchNumber"))','request.batchNumber().trim()');
 s=s.replace('request.get("expiryDate") == null || request.get("expiryDate").toString().isBlank() ? null : LocalDate.parse(request.get("expiryDate").toString())','request.expiryDate()');
 s=s.replace('if ("RECEIVED".equals(item.get("orderStatus"))', `var previous = jdbc.queryForList("select purchase_order_item_id,received_quantity,batch_number,expiry_date from inventory_batches where receipt_request_id=?", request.requestId());
        if (!previous.isEmpty()) {
            var receipt = previous.get(0);
            String priorExpiry = receipt.get("expiry_date") == null ? null : receipt.get("expiry_date").toString();
            if (!itemId.equals(receipt.get("purchase_order_item_id")) || request.quantity().compareTo((BigDecimal) receipt.get("received_quantity")) != 0 || !request.batchNumber().trim().equals(receipt.get("batch_number")) || !Objects.equals(priorExpiry, request.expiryDate() == null ? null : request.expiryDate().toString())) throw new IllegalArgumentException("Receipt request ID has already been used for different receipt details");
            return orderDetail(uuid(item.get("orderId")), email);
        }
        if ("RECEIVED".equals(item.get("orderStatus"))`);
 const start=s.indexOf('        BigDecimal before = jdbc.query("select on_hand_quantity');
 const end=s.indexOf('        UUID batchId',start);
 s=s.slice(0,start)+`        one("select id from warehouses where id=? and status='ACTIVE'", warehouseId);
        one("select id from warehouse_zones where id=? and warehouse_id=? and status='ACTIVE'", zoneId, warehouseId);
        one("select id from products where id=? and status='ACTIVE'", productId);
        // Ensure the row exists before locking; concurrent first receipts serialize here.
        jdbc.update("insert into inventory(warehouse_id,zone_id,product_id) values (?,?,?) on conflict(warehouse_id,zone_id,product_id) do nothing", warehouseId, zoneId, productId);
        var stock = one("select on_hand_quantity,reserved_quantity from inventory where warehouse_id=? and zone_id=? and product_id=? for update", warehouseId, zoneId, productId);
        BigDecimal before = decimal(stock.get("on_hand_quantity"));
        BigDecimal reserved = decimal(stock.get("reserved_quantity"));
        BigDecimal after = before.add(quantity);
        jdbc.update("update inventory set on_hand_quantity=?,version=version+1,updated_at=current_timestamp where warehouse_id=? and zone_id=? and product_id=?", after, warehouseId, zoneId, productId);
`+s.slice(end);
 s=s.replace('received_quantity,current_quantity,received_by)\n                values (?,?,?,?,?,?,?, ?,?) returning id','received_quantity,current_quantity,received_by,receipt_request_id)\n                values (?,?,?,?,?,?,?,?,?,?) returning id');
 s=s.replace('batchNumber, expiry, quantity, quantity, actor);','batchNumber, expiry, quantity, quantity, actor, request.requestId());');
 s=s.replace("values (?,?,?,'STOCK_IN',?,?,?,0,0,'PURCHASE_ORDER',?,?,?)", "values (?,?,?,'STOCK_IN',?,?,?,?,?,'PURCHASE_ORDER',?,?,?)");
 s=s.replace('quantity, before, after, uuid(item.get("orderId"))','quantity, before, after, reserved, reserved, uuid(item.get("orderId"))');
 s=s.replace('"batchNumber", batchNumber));','"batchNumber", batchNumber, "warehouseId", warehouseId, "productId", productId));');
 const x=s.indexOf('    private void consumeTrackedBatches('),y=s.indexOf('    private Map<String, Object> countDetail',x);
 s=s.slice(0,x)+s.slice(y);
 return s;
});
edit(root+'service/InventoryService.java',s=>{
 s=s.replace('private final JdbcTemplate jdbc;', 'private final JdbcTemplate jdbc;\n    private final BatchService batches;');
 s=s.replace('AuditService audit, JdbcTemplate jdbc)', 'AuditService audit, JdbcTemplate jdbc, BatchService batches)');
 s=s.replace('this.jdbc=jdbc;', 'this.jdbc=jdbc; this.batches=batches;');
 s=s.replace('Inventory inv=inventory.lockByLocation', 'jdbc.update("insert into inventory(warehouse_id,zone_id,product_id) values (?,?,?) on conflict(warehouse_id,zone_id,product_id) do nothing",wh.getId(),zone.getId(),product.getId());\n        Inventory inv=inventory.lockByLocation');
 s=s.replace('inventory.save(inv);', 'inventory.saveAndFlush(inv);');
 s=s.replace('consumeTrackedBatches(wh.getId(),zone.getId(),product.getId(),r.quantity());', 'batches.consume(wh.getId(),zone.getId(),product.getId(),r.quantity(),before,actor.getId(),r.referenceType(),r.referenceId());\n        if(!subtract&&!reservation)batches.receive(wh.getId(),zone.getId(),product.getId(),r.quantity(),actor.getId(),r.referenceType(),r.referenceId());');
 const a=s.indexOf('    private void consumeTrackedBatches('),b=s.indexOf('    private Inventory newInventory',a);
 return s.slice(0,a)+s.slice(b);
});
edit(root+'entity/Inventory.java',s=>s.replace('return availableQuantity==null?onHandQuantity.subtract(reservedQuantity):availableQuantity;', 'return onHandQuantity.subtract(reservedQuantity);'));
edit(root+'exception/GlobalExceptionHandler.java',s=>s.replace('@ExceptionHandler({IllegalArgumentException.class, DataIntegrityViolationException.class})', `@ExceptionHandler(IllegalArgumentException.class) ResponseEntity<ErrorResponse> invalidOperation(IllegalArgumentException ex, HttpServletRequest r) { return error(HttpStatus.BAD_REQUEST, ex.getMessage(), "INVALID_REQUEST", Map.of(), r); }
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class, org.springframework.web.bind.MissingServletRequestParameterException.class}) ResponseEntity<ErrorResponse> malformed(Exception ex, HttpServletRequest r) { return error(HttpStatus.BAD_REQUEST, "Request contains missing or invalid values", "INVALID_REQUEST", Map.of(), r); }
    @ExceptionHandler(DataIntegrityViolationException.class)`));
