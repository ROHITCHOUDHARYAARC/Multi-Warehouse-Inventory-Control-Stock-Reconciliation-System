package com.rohit.inventory.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class OperationsRequests {
    private OperationsRequests() {}
    public record Count(@NotNull UUID warehouseId, UUID zoneId, @Size(max=500) String notes) {}
    public record CountItem(@NotNull @DecimalMin("0") @Digits(integer=15, fraction=3) BigDecimal physicalQuantity,
                            @Size(max=500) String notes) {}
    public record Review(@NotBlank @Size(max=500) String notes) {}
    public record PurchaseOrder(@NotNull UUID supplierId, @NotNull UUID warehouseId, @Size(max=500) String notes,
                                @NotEmpty @Size(max=100) List<@Valid PurchaseLine> items) {}
    public record PurchaseLine(@NotNull UUID productId, @NotNull UUID zoneId,
                               @NotNull @DecimalMin("0.001") @Digits(integer=15, fraction=3) BigDecimal quantity,
                               @NotNull @DecimalMin("0") @Digits(integer=15, fraction=4) BigDecimal unitCost) {}
    public record Receipt(@NotNull UUID requestId,
                          @NotNull @DecimalMin("0.001") @Digits(integer=15, fraction=3) BigDecimal quantity,
                          @NotBlank @Size(max=100) String batchNumber, @FutureOrPresent LocalDate expiryDate) {}
}
