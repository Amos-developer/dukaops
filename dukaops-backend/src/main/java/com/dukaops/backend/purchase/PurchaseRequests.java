package com.dukaops.backend.purchase;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public final class PurchaseRequests {
    private PurchaseRequests() {}
    public record Item(@NotNull UUID productId,
            @NotNull @DecimalMin("0.001") @Digits(integer=9, fraction=3) BigDecimal quantity,
            @NotNull @DecimalMin("0") @Digits(integer=10, fraction=2) BigDecimal unitCost) {}
    public record Create(@NotNull UUID requestKey, @NotNull UUID supplierId, @NotNull UUID branchId,
            @Size(max=100) String reference, @Size(max=2000) String notes, LocalDate dueDate,
            @NotEmpty @Size(max=100) List<@NotNull @Valid Item> items) {}
    public record ReceivedItem(@NotNull UUID productId,
            @NotNull @DecimalMin("0.001") @Digits(integer=9, fraction=3) BigDecimal quantity) {}
    public record Receive(@NotNull UUID requestKey,
            @NotEmpty @Size(max=100) List<@NotNull @Valid ReceivedItem> items) {}
    public enum Method { CASH, MOBILE_MONEY, BANK }
    public record Payment(@NotNull UUID requestKey,
            @NotNull @DecimalMin("0.01") @Digits(integer=16, fraction=2) BigDecimal amount,
            @NotNull Method method, @Size(max=100) String reference) {}
}
