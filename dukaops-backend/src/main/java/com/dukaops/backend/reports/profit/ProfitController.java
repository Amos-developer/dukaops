package com.dukaops.backend.reports.profit;

import java.time.LocalDate;
import java.util.*;
import com.dukaops.backend.auth.TenantUserPrincipal;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reports/profit")
public class ProfitController {
    private final ProfitService service;
    public ProfitController(ProfitService service) { this.service=service; }
    @GetMapping("/configuration") public Map<String,Object> configuration(@AuthenticationPrincipal TenantUserPrincipal actor) { return service.configuration(actor); }
    @GetMapping public Map<String,Object> report(@AuthenticationPrincipal TenantUserPrincipal actor,@RequestParam(required=false) UUID branchId,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(actor,branchId,from,to);
    }
    @GetMapping("/expenses") public Map<String,Object> expenses(@AuthenticationPrincipal TenantUserPrincipal actor,@RequestParam(required=false) UUID branchId,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="false") boolean includeVoided) {
        return service.expenses(actor,branchId,from,to,page,includeVoided);
    }
    @PostMapping("/expenses") public Map<String,Object> createExpense(@AuthenticationPrincipal TenantUserPrincipal actor,@Valid @RequestBody ProfitRequests.Expense request) { return service.createExpense(actor,request); }
    @PostMapping("/expenses/{id}/void") public Map<String,Object> voidExpense(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,@Valid @RequestBody ProfitRequests.VoidExpense request) { return service.voidExpense(actor,id,request); }
    @GetMapping("/missing-costs") public Map<String,Object> missingCosts(@AuthenticationPrincipal TenantUserPrincipal actor,@RequestParam(required=false) UUID branchId,
            @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to,@RequestParam(defaultValue="0") int page) {
        return service.missingCosts(actor,branchId,from,to,page);
    }
    @PutMapping("/costs/{id}") public Map<String,Object> recordCost(@AuthenticationPrincipal TenantUserPrincipal actor,@PathVariable UUID id,@Valid @RequestBody ProfitRequests.HistoricalCost request) { return service.recordCost(actor,id,request); }
}
