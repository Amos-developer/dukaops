package com.dukaops.backend.contact.dto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import com.dukaops.backend.contact.ContactStatus;
public record CustomerResponse(UUID id,String name,String phone,String email,String address,String notes,
        ContactStatus status,Instant createdAt,Instant updatedAt,long totalOrders,long completedOrders,
        BigDecimal totalSpent,Instant lastPurchaseAt) {}
