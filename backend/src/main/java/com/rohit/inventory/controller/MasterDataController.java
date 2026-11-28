package com.rohit.inventory.controller;
import com.rohit.inventory.dto.request.*; import com.rohit.inventory.dto.response.*; import com.rohit.inventory.entity.*; import com.rohit.inventory.service.*; import jakarta.validation.Valid; import java.util.*; import org.springframework.data.domain.*; import org.springframework.data.web.PageableDefault; import org.springframework.security.access.prepost.PreAuthorize; import org.springframework.security.core.annotation.AuthenticationPrincipal; import org.springframework.security.core.userdetails.UserDetails; import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1")
public class MasterDataController {
    private final MasterDataService data;
    private final UserService users;

    public MasterDataController(MasterDataService data, UserService users) {
        this.data = data;
        this.users = users;
    }

    private UUID actor(UserDetails user) { return users.idForEmail(user.getUsername()); }

    @GetMapping("/warehouses")
    @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
    public ApiResponse<Page<MasterDataResponse>> warehouses(@RequestParam(required = false) String search,
            @RequestParam(required = false) WarehouseStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable page) {
        return ApiResponse.success("Warehouses retrieved successfully", data.warehouses(search, status, page));
    }

    @GetMapping("/warehouses/{id}")
    @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
    public ApiResponse<MasterDataResponse> warehouse(@PathVariable UUID id) {
        return ApiResponse.success("Warehouse retrieved successfully", data.warehouse(id));
    }

    @PostMapping("/warehouses")
    @PreAuthorize("hasAuthority('WAREHOUSE_CREATE')")
    public ApiResponse<MasterDataResponse> createWarehouse(@Valid @RequestBody WarehouseRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Warehouse created successfully", data.warehouse(request, actor(user), null));
    }

    @PutMapping("/warehouses/{id}")
    @PreAuthorize("hasAuthority('WAREHOUSE_UPDATE')")
    public ApiResponse<MasterDataResponse> updateWarehouse(@PathVariable UUID id,
            @Valid @RequestBody WarehouseRequest request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Warehouse updated successfully", data.warehouse(request, actor(user), id));
    }

    @DeleteMapping("/warehouses/{id}")
    @PreAuthorize("hasAuthority('WAREHOUSE_UPDATE')")
    public ApiResponse<MasterDataResponse> deleteWarehouse(@PathVariable UUID id,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Warehouse deactivated successfully", data.warehouseStatus(id, WarehouseStatus.INACTIVE, actor(user)));
    }

    @PatchMapping("/warehouses/{id}/status")
    @PreAuthorize("hasAuthority('WAREHOUSE_UPDATE')")
    public ApiResponse<MasterDataResponse> statusWarehouse(@PathVariable UUID id, @RequestParam WarehouseStatus status,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Warehouse status updated successfully", data.warehouseStatus(id, status, actor(user)));
    }

    @GetMapping("/warehouses/{id}/zones")
    @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
    public ApiResponse<List<MasterDataResponse>> zones(@PathVariable UUID id) {
        return ApiResponse.success("Zones retrieved successfully", data.zoneList(id));
    }

    @GetMapping("/warehouses/{warehouseId}/zones/{zoneId}")
    @PreAuthorize("hasAuthority('WAREHOUSE_READ')")
    public ApiResponse<MasterDataResponse> zone(@PathVariable UUID warehouseId, @PathVariable UUID zoneId) {
        return ApiResponse.success("Zone retrieved successfully", data.zone(warehouseId, zoneId));
    }

    @PostMapping("/warehouses/{id}/zones")
    @PreAuthorize("hasAuthority('WAREHOUSE_UPDATE')")
    public ApiResponse<MasterDataResponse> createZone(@PathVariable UUID id, @Valid @RequestBody ZoneRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Zone created successfully", data.zone(id, request, actor(user), null));
    }

    @PutMapping("/warehouses/{warehouseId}/zones/{zoneId}")
    @PreAuthorize("hasAuthority('WAREHOUSE_UPDATE')")
    public ApiResponse<MasterDataResponse> updateZone(@PathVariable UUID warehouseId, @PathVariable UUID zoneId,
            @Valid @RequestBody ZoneRequest request, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Zone updated successfully", data.zone(warehouseId, request, actor(user), zoneId));
    }

    @DeleteMapping("/warehouses/{warehouseId}/zones/{zoneId}")
    @PreAuthorize("hasAuthority('WAREHOUSE_UPDATE')")
    public ApiResponse<MasterDataResponse> deleteZone(@PathVariable UUID warehouseId, @PathVariable UUID zoneId,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Zone deactivated successfully", data.zoneStatus(warehouseId, zoneId, WarehouseStatus.INACTIVE, actor(user)));
    }

    @GetMapping("/products")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ApiResponse<Page<MasterDataResponse>> products(@RequestParam(required = false) String search,
            @RequestParam(required = false) ProductStatus status, @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID supplierId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable page) {
        return ApiResponse.success("Products retrieved successfully", data.products(search, status, categoryId, supplierId, page));
    }

    @GetMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ApiResponse<MasterDataResponse> product(@PathVariable UUID id) {
        return ApiResponse.success("Product retrieved successfully", data.product(id));
    }

    @PostMapping("/products")
    @PreAuthorize("hasAuthority('PRODUCT_CREATE')")
    public ApiResponse<MasterDataResponse> createProduct(@Valid @RequestBody ProductRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Product created successfully", data.product(request, actor(user), null));
    }

    @PutMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> updateProduct(@PathVariable UUID id, @Valid @RequestBody ProductRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Product updated successfully", data.product(request, actor(user), id));
    }

    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> deleteProduct(@PathVariable UUID id, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Product deactivated successfully", data.productStatus(id, ProductStatus.INACTIVE, actor(user)));
    }

    @PatchMapping("/products/{id}/status")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> productStatus(@PathVariable UUID id, @RequestParam ProductStatus status,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Product status updated successfully", data.productStatus(id, status, actor(user)));
    }

    @GetMapping("/categories")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ApiResponse<List<MasterDataResponse>> categories() {
        return ApiResponse.success("Categories retrieved successfully", data.categories());
    }

    @GetMapping("/categories/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ApiResponse<MasterDataResponse> category(@PathVariable UUID id) {
        return ApiResponse.success("Category retrieved successfully", data.category(id));
    }

    @PostMapping("/categories")
    @PreAuthorize("hasAuthority('PRODUCT_CREATE')")
    public ApiResponse<MasterDataResponse> createCategory(@Valid @RequestBody CategoryRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Category created successfully", data.category(request, actor(user), null));
    }

    @PutMapping("/categories/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> updateCategory(@PathVariable UUID id, @Valid @RequestBody CategoryRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Category updated successfully", data.category(request, actor(user), id));
    }

    @DeleteMapping("/categories/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> deleteCategory(@PathVariable UUID id, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Category deactivated successfully", data.categoryStatus(id, ProductStatus.INACTIVE, actor(user)));
    }

    @PatchMapping("/categories/{id}/status")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> categoryStatus(@PathVariable UUID id, @RequestParam ProductStatus status,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Category status updated successfully", data.categoryStatus(id, status, actor(user)));
    }

    @GetMapping("/suppliers")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ApiResponse<List<MasterDataResponse>> suppliers() {
        return ApiResponse.success("Suppliers retrieved successfully", data.suppliers());
    }

    @GetMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_READ')")
    public ApiResponse<MasterDataResponse> supplier(@PathVariable UUID id) {
        return ApiResponse.success("Supplier retrieved successfully", data.supplier(id));
    }

    @PostMapping("/suppliers")
    @PreAuthorize("hasAuthority('PRODUCT_CREATE')")
    public ApiResponse<MasterDataResponse> createSupplier(@Valid @RequestBody SupplierRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Supplier created successfully", data.supplier(request, actor(user), null));
    }

    @PutMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> updateSupplier(@PathVariable UUID id, @Valid @RequestBody SupplierRequest request,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Supplier updated successfully", data.supplier(request, actor(user), id));
    }

    @DeleteMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> deleteSupplier(@PathVariable UUID id, @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Supplier deactivated successfully", data.supplierStatus(id, ProductStatus.INACTIVE, actor(user)));
    }

    @PatchMapping("/suppliers/{id}/status")
    @PreAuthorize("hasAuthority('PRODUCT_UPDATE')")
    public ApiResponse<MasterDataResponse> supplierStatus(@PathVariable UUID id, @RequestParam ProductStatus status,
            @AuthenticationPrincipal UserDetails user) {
        return ApiResponse.success("Supplier status updated successfully", data.supplierStatus(id, status, actor(user)));
    }
}
