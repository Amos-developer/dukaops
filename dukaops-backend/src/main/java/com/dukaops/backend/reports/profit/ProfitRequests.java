package com.dukaops.backend.reports.profit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import jakarta.validation.constraints.*;

public final class ProfitRequests {
    private ProfitRequests() {}
    public enum Category { RENT,SALARIES,TRANSPORT,UTILITIES,OTHER }
    public record Expense(@NotNull UUID requestKey,@NotNull UUID branchId,@NotNull LocalDate incurredOn,
            @NotNull Category category,@NotBlank @Size(max=500) String description,@Size(max=100) String reference,
            @NotNull @DecimalMin("0.01") @Digits(integer=12,fraction=2) BigDecimal amount) {}
    public record VoidExpense(@NotBlank @Size(min=3,max=500) String reason) {}
    public record HistoricalCost(@NotNull @DecimalMin("0") @Digits(integer=10,fraction=2) BigDecimal unitCost,
            @NotBlank @Size(min=5,max=500) String reason) {}
}
