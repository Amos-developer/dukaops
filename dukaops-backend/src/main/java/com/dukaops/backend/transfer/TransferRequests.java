package com.dukaops.backend.transfer;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public final class TransferRequests {
    private TransferRequests() {}
    public record Item(@NotNull UUID productId,
            @NotNull @DecimalMin("0.001") @Digits(integer=11,fraction=3) BigDecimal quantity) {}
    public record Create(@NotNull UUID requestKey, @NotNull UUID sourceBranchId, @NotNull UUID destinationBranchId,
            @Size(max=100) String reference, @Size(max=2000) String notes,
            @NotEmpty @Size(max=100) List<@NotNull @Valid Item> items) {}
    public record Action(@NotNull UUID requestKey) {}
    public record Receive(@NotNull UUID requestKey, @Size(max=2000) String notes,
            @NotEmpty @Size(max=100) List<@NotNull @Valid Item> items) {}
}
