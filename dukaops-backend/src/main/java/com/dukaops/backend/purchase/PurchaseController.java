package com.dukaops.backend.purchase;

import java.util.Map;
import java.util.UUID;
import com.dukaops.backend.auth.TenantUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {
    private final PurchaseService service;
    public PurchaseController(PurchaseService service) { this.service = service; }
    @GetMapping public Map<String,Object> list(@AuthenticationPrincipal TenantUserPrincipal actor,
            @RequestParam(required=false) UUID branchId, @RequestParam(defaultValue="") String status,
            @RequestParam(defaultValue="") String search, @RequestParam(defaultValue="0") int page) {
        return service.list(actor, branchId, status, search, page);
    }
    @GetMapping("/{id}") public Map<String,Object> detail(@AuthenticationPrincipal TenantUserPrincipal actor, @PathVariable UUID id) {
        return service.detail(actor, id);
    }
    @PostMapping public Map<String,Object> create(@AuthenticationPrincipal TenantUserPrincipal actor, @Valid @RequestBody PurchaseRequests.Create request) {
        return service.create(actor, request);
    }
    @PostMapping("/{id}/receipts") public Map<String,Object> receive(@AuthenticationPrincipal TenantUserPrincipal actor, @PathVariable UUID id,
            @Valid @RequestBody PurchaseRequests.Receive request) { return service.receive(actor, id, request); }
    @PostMapping("/{id}/payments") public Map<String,Object> pay(@AuthenticationPrincipal TenantUserPrincipal actor, @PathVariable UUID id,
            @Valid @RequestBody PurchaseRequests.Payment request) { return service.pay(actor, id, request); }
    @PostMapping("/{id}/cancel") public Map<String,Object> cancel(@AuthenticationPrincipal TenantUserPrincipal actor, @PathVariable UUID id) {
        return service.cancel(actor, id);
    }
}
