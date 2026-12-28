package com.dukaops.backend.sales;

import java.util.UUID;
import com.dukaops.backend.auth.TenantUserPrincipal;
import com.dukaops.backend.sales.dto.SalesOrderResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/sales")
public class SalesCustomerController {
    private final SalesService service;
    public SalesCustomerController(SalesService service) { this.service=service; }
    public record LinkCustomer(@NotNull UUID customerId) {}
    @GetMapping("/customers")
    public Page<SalesService.CustomerChoice> customers(@AuthenticationPrincipal TenantUserPrincipal actor,
            @RequestParam UUID branchId,@RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page) {
        return service.customerChoices(actor,branchId,search,page);
    }
    @GetMapping("/unlinked-orders")
    public Page<SalesOrderResponse> unlinked(@AuthenticationPrincipal TenantUserPrincipal actor,
            @RequestParam(defaultValue="") String search,@RequestParam(defaultValue="0") int page) {
        return service.unlinked(actor,search,page);
    }
    @PutMapping("/orders/{id}/customer")
    public SalesOrderResponse link(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,
            @Valid @RequestBody LinkCustomer request) { return service.linkCustomer(actor,id,request.customerId()); }
}
