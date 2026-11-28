package com.rohit.inventory.controller;

import com.rohit.inventory.dto.response.ApiResponse;
import com.rohit.inventory.service.OperationsWorkflowService;
import jakarta.validation.Valid;
import com.rohit.inventory.dto.request.OperationsRequests.*;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/operations")
public class OperationsWorkflowController {
    private final OperationsWorkflowService service;

    public OperationsWorkflowController(OperationsWorkflowService service) { this.service = service; }

    @GetMapping("/scan")
    @PreAuthorize("hasAuthority('PRODUCT_READ') or hasAuthority('INVENTORY_READ')")
    public ApiResponse<Map<String, Object>> scan(@RequestParam String code, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Product and stock locations retrieved successfully", service.scan(code, user.getUsername()));
    }

    @GetMapping("/reports/stock")
    @PreAuthorize("hasAuthority('REPORT_READ') or hasAuthority('INVENTORY_READ')")
    public ApiResponse<List<Map<String, Object>>> report(@AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Stock report retrieved successfully", service.report(user.getUsername()));
    }

    @GetMapping("/batches")
    @PreAuthorize("hasAuthority('INVENTORY_READ')")
    public ApiResponse<List<Map<String, Object>>> batches(@RequestParam(defaultValue = "90") int expiringWithinDays, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Batch and expiry records retrieved successfully", service.batches(expiringWithinDays, user.getUsername()));
    }

    @GetMapping("/counts")
    @PreAuthorize("hasAuthority('RECONCILIATION_READ') or hasAuthority('INVENTORY_READ')")
    public ApiResponse<List<Map<String, Object>>> counts(@AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Stock counts retrieved successfully", service.counts(user.getUsername()));
    }

    @PostMapping("/counts")
    @PreAuthorize("hasAuthority('RECONCILIATION_CREATE') or hasAuthority('INVENTORY_ADJUST')")
    public ApiResponse<Map<String, Object>> createCount(@Valid @RequestBody Count request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Stock count created successfully", service.createCount(request.warehouseId(), request.zoneId(), request.notes(), user.getUsername()));
    }

    @PutMapping("/counts/{countId}/items/{itemId}")
    @PreAuthorize("hasAuthority('RECONCILIATION_CREATE') or hasAuthority('INVENTORY_ADJUST')")
    public ApiResponse<Map<String, Object>> countItem(@PathVariable UUID countId, @PathVariable UUID itemId,
            @Valid @RequestBody CountItem request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Counted quantity saved successfully", service.countItem(countId, itemId, request.physicalQuantity(), request.notes(), user.getUsername()));
    }

    @PostMapping("/counts/{countId}/reject")
    @PreAuthorize("hasAuthority('RECONCILIATION_APPROVE')")
    public ApiResponse<Map<String, Object>> rejectCount(@PathVariable UUID countId, @Valid @RequestBody Review request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Count rejected; start a fresh count to recount current stock", service.rejectCount(countId, request.notes(), user.getUsername()));
    }

    @PostMapping("/counts/{countId}/submit")
    @PreAuthorize("hasAuthority('RECONCILIATION_CREATE') or hasAuthority('INVENTORY_ADJUST')")
    public ApiResponse<Map<String, Object>> submitCount(@PathVariable UUID countId, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Stock count submitted for reconciliation review", service.submitCount(countId, user.getUsername()));
    }

    @PostMapping("/counts/{countId}/approve")
    @PreAuthorize("hasAuthority('RECONCILIATION_APPROVE')")
    public ApiResponse<Map<String, Object>> approveCount(@PathVariable UUID countId, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Reconciliation approved and stock adjustments applied", service.approveCount(countId, user.getUsername()));
    }

    @GetMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('PRODUCT_READ') or hasAuthority('INVENTORY_READ')")
    public ApiResponse<List<Map<String, Object>>> purchaseOrders(@AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Purchase orders retrieved successfully", service.purchaseOrders(user.getUsername()));
    }

    @PostMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('PRODUCT_CREATE') or hasAuthority('INVENTORY_ADJUST')")
    public ApiResponse<Map<String, Object>> createPurchaseOrder(@Valid @RequestBody PurchaseOrder request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Purchase order created successfully", service.createPurchaseOrder(request, user.getUsername()));
    }

    @PostMapping("/purchase-order-items/{itemId}/receive")
    @PreAuthorize("hasAuthority('INVENTORY_ADJUST')")
    public ApiResponse<Map<String, Object>> receivePurchaseOrderItem(@PathVariable UUID itemId, @Valid @RequestBody Receipt request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Purchase order receipt recorded successfully", service.receivePurchaseOrderItem(itemId, request, user.getUsername()));
    }
}
