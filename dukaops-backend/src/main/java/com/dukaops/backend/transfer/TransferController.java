package com.dukaops.backend.transfer;

import java.util.Map;
import java.util.UUID;
import com.dukaops.backend.auth.TenantUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {
    private final TransferService service;
    public TransferController(TransferService service) { this.service=service; }
    @GetMapping public Map<String,Object> list(@AuthenticationPrincipal TenantUserPrincipal actor,
            @RequestParam(required=false) UUID branchId, @RequestParam(defaultValue="") String status,
            @RequestParam(defaultValue="") String search, @RequestParam(defaultValue="0") int page) {
        return service.list(actor,branchId,status,search,page);
    }
    @GetMapping("/options") public Map<String,Object> options(@AuthenticationPrincipal TenantUserPrincipal actor,
            @RequestParam(required=false) UUID sourceBranchId) { return service.options(actor,sourceBranchId); }
    @GetMapping("/{id}") public Map<String,Object> detail(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id) {
        return service.detail(actor,id);
    }
    @PostMapping public Map<String,Object> create(@AuthenticationPrincipal TenantUserPrincipal actor,@Valid @RequestBody TransferRequests.Create request) {
        return service.create(actor,request);
    }
    @PostMapping("/{id}/approve") public Map<String,Object> approve(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,@Valid @RequestBody TransferRequests.Action request) {
        return service.approve(actor,id,request);
    }
    @PostMapping("/{id}/dispatch") public Map<String,Object> dispatch(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,@Valid @RequestBody TransferRequests.Action request) {
        return service.dispatch(actor,id,request);
    }
    @PostMapping("/{id}/receipts") public Map<String,Object> receive(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,@Valid @RequestBody TransferRequests.Receive request) {
        return service.receive(actor,id,request);
    }
    @PostMapping("/{id}/cancel") public Map<String,Object> cancel(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,@Valid @RequestBody TransferRequests.Action request) {
        return service.cancel(actor,id,request);
    }
}
