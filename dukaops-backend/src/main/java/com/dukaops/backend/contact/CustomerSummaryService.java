package com.dukaops.backend.contact;
import java.math.BigDecimal;
import com.dukaops.backend.auth.TenantUserPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class CustomerSummaryService {
    private final CustomerReadService customers;
    public CustomerSummaryService(CustomerReadService customers) { this.customers=customers; }
    public record Summary(long totalCustomers,long activeCustomers,BigDecimal totalSpent) {}
    @Transactional(readOnly=true)
    public Summary summary(TenantUserPrincipal actor) { return customers.summary(actor); }
}
