package com.dukaops.backend.sales.dto;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import com.dukaops.backend.sales.OrderStatus;
public record SalesOrderDetailResponse(UUID id,UUID branchId,String customerName,String customerPhone,
        OrderStatus status,BigDecimal totalAmount,Instant createdAt,List<Item> items,UUID customerId) {
    public record Item(UUID productId,String productName,String sku,BigDecimal quantity,BigDecimal unitPrice,BigDecimal lineTotal) {}
}
