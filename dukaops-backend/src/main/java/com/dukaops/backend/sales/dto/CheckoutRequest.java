package com.dukaops.backend.sales.dto;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.dukaops.backend.sales.PaymentMethod;
public record CheckoutRequest(@NotNull UUID branchId, @Size(max=150) String customerName,
        @Size(max=40) String customerPhone, @NotBlank @Size(max=100) String idempotencyKey,
        @NotNull PaymentMethod paymentMethod,
        @NotEmpty @Size(max=100) List<@NotNull @Valid CheckoutItemRequest> items, UUID customerId) {}
