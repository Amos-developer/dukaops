package com.dukaops.backend.contact;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.branch.*;
import com.dukaops.backend.branch.inventory.StockLevel;
import com.dukaops.backend.branch.inventory.repository.StockLevelRepository;
import com.dukaops.backend.product.*;
import com.dukaops.backend.sales.*;
import com.dukaops.backend.tenant.*;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @Transactional
class CustomerSalesIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantRepository tenants;
    @Autowired TenantUserRepository users;
    @Autowired BranchRepository branches;
    @Autowired TenantUserBranchAssignmentRepository assignments;
    @Autowired CustomerRepository customers;
    @Autowired ProductRepository products;
    @Autowired StockLevelRepository stock;
    @Autowired SalesOrderRepository orders;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    Tenant tenant,other;
    Branch main,hidden,foreignBranch;
    Product product;
    Customer customer,second,foreignCustomer;
    TenantUserPrincipal owner,admin,manager,staff,outsider;
    @BeforeEach void setup() {
        tenant=tenants.saveAndFlush(new Tenant("Customer sales","customer-sales-"+UUID.randomUUID()));
        other=tenants.saveAndFlush(new Tenant("Other business","customer-sales-other-"+UUID.randomUUID()));
        main=branches.saveAndFlush(new Branch(tenant,"Main","MAIN",true));hidden=branches.saveAndFlush(new Branch(tenant,"Hidden","HIDDEN",false));foreignBranch=branches.saveAndFlush(new Branch(other,"Foreign","FOREIGN",true));
        owner=account(tenant,UserRole.OWNER);admin=account(tenant,UserRole.ADMIN);manager=account(tenant,UserRole.MANAGER);staff=account(tenant,UserRole.STAFF);outsider=account(other,UserRole.OWNER);
        for(var actor:List.of(manager,staff)) assignments.saveAndFlush(new TenantUserBranchAssignment(tenant,users.findById(actor.getUserId()).orElseThrow(),main));
        customer=customers.saveAndFlush(new Customer(tenant,"Asha Buyer","0712345678","asha@example.com","Private address","Private notes"));
        second=customers.saveAndFlush(new Customer(tenant,"Second Buyer","0787654321",null,null,null));
        foreignCustomer=customers.saveAndFlush(new Customer(other,"Asha Foreign","0712345678",null,null,null));
        product=products.saveAndFlush(new Product(tenant,"CUSTOMER-SALE","Customer item",null,BigDecimal.TEN,BigDecimal.ONE));
        for(var branch:List.of(main,hidden)) {var level=new StockLevel(tenant,branch,product,BigDecimal.ONE);level.applyQuantityChange(new BigDecimal("100"));stock.saveAndFlush(level);}
    }
    TenantUserPrincipal account(Tenant business,UserRole role) {
        var member=users.saveAndFlush(new TenantUser(business,"Test "+role,UUID.randomUUID()+"@example.com","unused",role));
        return new TenantUserPrincipal(member.getId(),business.getId(),member.getEmail(),member.getPasswordHash(),role,true);
    }
    String checkout(UUID branch,UUID customerId,String key) {
        return "{\"branchId\":\"%s\",\"customerId\":%s,\"idempotencyKey\":\"%s\",\"paymentMethod\":\"CASH\",\"items\":[{\"productId\":\"%s\",\"quantity\":1}]}".formatted(branch,customerId==null?"null":"\""+customerId+"\"",key,product.getId());
    }
    void flush() {em.flush();em.clear();}
    UUID sale(Tenant business,Branch branch,Customer buyer,OrderStatus status,String amount) {
        var actor=business.getId().equals(tenant.getId())?owner:outsider;
        var order=new SalesOrder(business,branch,users.findById(actor.getUserId()).orElseThrow(),"Original sale name","0700000000",status,new BigDecimal(amount),UUID.randomUUID().toString());
        order.linkCustomer(buyer==null?null:buyer.getId());return orders.saveAndFlush(order).getId();
    }
    void link(TenantUserPrincipal actor,UUID saleId,UUID customerId) throws Exception {
        mvc.perform(put("/api/sales/orders/"+saleId+"/customer").with(user(actor)).contentType("application/json").content("{\"customerId\":\""+customerId+"\"}")).andExpect(status().isOk());flush();
    }
    @Test void everyRoleCanChooseAnActiveCustomerAtAssignedBranchCheckout() throws Exception {
        for(var actor:List.of(owner,admin,manager,staff)) mvc.perform(post("/api/sales/checkout").with(user(actor)).contentType("application/json").content(checkout(main.getId(),customer.getId(),UUID.randomUUID().toString())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.customerId").value(customer.getId().toString())).andExpect(jsonPath("$.customerName").value("Asha Buyer"));
        flush();mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(owner))).andExpect(jsonPath("$.totalOrders").value(4)).andExpect(jsonPath("$.completedOrders").value(4)).andExpect(jsonPath("$.totalSpent").value(40));
    }
    @Test void walkInCheckoutIsStillAvailableAndNamesNeverAutomaticallyLinkCustomers() throws Exception {
        String body=checkout(main.getId(),null,UUID.randomUUID().toString()).replace("\"customerId\":null","\"customerName\":\"Asha Buyer\",\"customerPhone\":\"0712345678\"");
        mvc.perform(post("/api/sales/checkout").with(user(staff)).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.customerId").isEmpty());flush();
        mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(owner))).andExpect(jsonPath("$.totalOrders").value(0)).andExpect(jsonPath("$.totalSpent").value(0));
    }
    @Test void theServerUsesVerifiedCustomerDetailsInsteadOfCallerSuppliedSnapshots() throws Exception {
        String body=checkout(main.getId(),customer.getId(),UUID.randomUUID().toString()).replace("\"paymentMethod\"","\"customerName\":\"Forged name\",\"customerPhone\":\"wrong\",\"paymentMethod\"");
        mvc.perform(post("/api/sales/checkout").with(user(staff)).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.customerName").value("Asha Buyer")).andExpect(jsonPath("$.customerPhone").value("0712345678"));
    }
    @Test void inactiveForeignAndUnknownCustomersAreRejectedWithoutRecordingASale() throws Exception {
        customer.setStatus(ContactStatus.INACTIVE);customers.saveAndFlush(customer);
        for(var buyer:List.of(customer.getId(),foreignCustomer.getId(),UUID.randomUUID())) {
            int expected=buyer.equals(customer.getId())?400:404;
            mvc.perform(post("/api/sales/checkout").with(user(staff)).contentType("application/json").content(checkout(main.getId(),buyer,UUID.randomUUID().toString()))).andExpect(status().is(expected));
        }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM sales_orders WHERE tenant_id=?",Integer.class,tenant.getId()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM sales_payments WHERE tenant_id=?",Integer.class,tenant.getId()));
    }
    @Test void branchAssignmentsApplyToCustomerSearchAndLinkedCheckout() throws Exception {
        for(var actor:List.of(manager,staff)) {
            mvc.perform(get("/api/sales/customers").with(user(actor)).param("branchId",hidden.getId().toString()).param("search","Asha")).andExpect(status().isForbidden());
            mvc.perform(post("/api/sales/checkout").with(user(actor)).contentType("application/json").content(checkout(hidden.getId(),customer.getId(),UUID.randomUUID().toString()))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/sales/customers").with(user(owner)).param("branchId",foreignBranch.getId().toString()).param("search","Asha")).andExpect(status().isNotFound());
    }
    @Test void pointOfSaleSearchReturnsOnlyMinimalActiveTenantCustomerDetails() throws Exception {
        second.setStatus(ContactStatus.INACTIVE);customers.saveAndFlush(second);
        for(var actor:List.of(owner,admin,manager,staff)) {
            mvc.perform(get("/api/sales/customers").with(user(actor)).param("branchId",main.getId().toString()).param("search","Asha"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].id").value(customer.getId().toString()))
                    .andExpect(jsonPath("$.content[0].email").doesNotExist()).andExpect(jsonPath("$.content[0].address").doesNotExist()).andExpect(jsonPath("$.content[0].notes").doesNotExist()).andExpect(jsonPath("$.content[0].totalSpent").doesNotExist());
        }
        mvc.perform(get("/api/sales/customers").with(user(staff)).param("branchId",main.getId().toString()).param("search","Second")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/sales/customers").with(user(staff)).param("branchId",main.getId().toString()).param("search","a")).andExpect(jsonPath("$.content.length()").value(0));
    }
    @Test void checkoutSearchIsPagedAndSupportsPhoneSearch() throws Exception {
        for(int i=0;i<12;i++)customers.saveAndFlush(new Customer(tenant,"Lookup "+i,"07800000"+i,null,null,null));
        mvc.perform(get("/api/sales/customers").with(user(staff)).param("branchId",main.getId().toString()).param("search","Lookup")).andExpect(jsonPath("$.content.length()").value(10)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/sales/customers").with(user(staff)).param("branchId",main.getId().toString()).param("search","Lookup").param("page","1")).andExpect(jsonPath("$.content.length()").value(2));
        mvc.perform(get("/api/sales/customers").with(user(manager)).param("branchId",main.getId().toString()).param("search","071234" )).andExpect(jsonPath("$.content[0].id").value(customer.getId().toString()));
    }
    @Test void managersAndStaffCannotReadCustomerSpendingOrLinkHistoricalSales() throws Exception {
        UUID id=sale(tenant,main,null,OrderStatus.COMPLETED,"10");
        for(var actor:List.of(manager,staff)) {
            for(String path:List.of("/api/contacts/customers","/api/contacts/customers/summary","/api/contacts/customers/"+customer.getId(),"/api/contacts/customers/"+customer.getId()+"/sales","/api/sales/unlinked-orders"))
                mvc.perform(get(path).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(put("/api/sales/orders/"+id+"/customer").with(user(actor)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/contacts/customers").with(user(actor)).contentType("application/json").content("{\"name\":\"Not allowed\"}")).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/sales/customers").param("branchId",main.getId().toString()).param("search","Asha")).andExpect(status().isUnauthorized());
    }
    @Test void spendingUsesOnlyCompletedLinkedSalesAndCountsOrdersOnce() throws Exception {
        sale(tenant,main,customer,OrderStatus.COMPLETED,"0.10");sale(tenant,hidden,customer,OrderStatus.COMPLETED,"0.20");
        sale(tenant,main,customer,OrderStatus.PENDING,"100");sale(tenant,main,customer,OrderStatus.CANCELLED,"200");sale(tenant,main,null,OrderStatus.COMPLETED,"500");sale(other,foreignBranch,foreignCustomer,OrderStatus.COMPLETED,"900");
        for(var actor:List.of(owner,admin)) mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(actor))).andExpect(jsonPath("$.totalOrders").value(4)).andExpect(jsonPath("$.completedOrders").value(2)).andExpect(jsonPath("$.totalSpent").value(0.30));
        mvc.perform(get("/api/contacts/customers/summary").with(user(owner))).andExpect(jsonPath("$.totalSpent").value(0.30)).andExpect(jsonPath("$.totalCustomers").value(2));
        mvc.perform(get("/api/contacts/customers/"+customer.getId()+"/sales").with(user(owner))).andExpect(jsonPath("$.totalElements").value(4));
    }
    @Test void lastPurchaseIgnoresNewerCancelledSalesAndHistoryCanBeFiltered() throws Exception {
        UUID complete=sale(tenant,main,customer,OrderStatus.COMPLETED,"10"),cancelled=sale(tenant,main,customer,OrderStatus.CANCELLED,"20");
        jdbc.update("UPDATE sales_orders SET created_at='2026-01-01T00:00:00Z' WHERE id=?",complete);jdbc.update("UPDATE sales_orders SET created_at='2026-02-01T00:00:00Z' WHERE id=?",cancelled);
        mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(owner))).andExpect(jsonPath("$.lastPurchaseAt").value("2026-01-01T00:00:00Z"));
        mvc.perform(get("/api/contacts/customers/"+customer.getId()+"/sales").with(user(owner)).param("status","COMPLETED")).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].id").value(complete.toString()));
    }
    @Test void ownerAndAdminCanLinkOldSalesWithoutChangingSnapshotsOrStock() throws Exception {
        for(var actor:List.of(owner,admin)) {
            UUID id=sale(tenant,hidden,null,OrderStatus.COMPLETED,"12.50");link(actor,id,customer.getId());link(actor,id,customer.getId());
            mvc.perform(get("/api/sales/orders/"+id).with(user(owner))).andExpect(jsonPath("$.customerId").value(customer.getId().toString())).andExpect(jsonPath("$.customerName").value("Original sale name")).andExpect(jsonPath("$.customerPhone").value("0700000000"));
        }
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM security_audit_events WHERE tenant_id=? AND action='SALE_CUSTOMER_LINKED'",Integer.class,tenant.getId()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE tenant_id=?",Integer.class,tenant.getId()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM sales_payments WHERE tenant_id=?",Integer.class,tenant.getId()));
    }
    @Test void aSaleCannotBeReassignedToAnotherCustomerOrAnotherBusiness() throws Exception {
        UUID id=sale(tenant,main,null,OrderStatus.COMPLETED,"10");link(owner,id,customer.getId());
        mvc.perform(put("/api/sales/orders/"+id+"/customer").with(user(admin)).contentType("application/json").content("{\"customerId\":\""+second.getId()+"\"}")).andExpect(status().isConflict());
        UUID unlinked=sale(tenant,main,null,OrderStatus.COMPLETED,"10");
        mvc.perform(put("/api/sales/orders/"+unlinked+"/customer").with(user(owner)).contentType("application/json").content("{\"customerId\":\""+foreignCustomer.getId()+"\"}")).andExpect(status().isNotFound());
        mvc.perform(put("/api/sales/orders/"+unlinked+"/customer").with(user(outsider)).contentType("application/json").content("{\"customerId\":\""+foreignCustomer.getId()+"\"}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/contacts/customers/"+customer.getId()+"/sales").with(user(outsider))).andExpect(status().isNotFound());
    }
    @Test void editingOrDeactivatingCustomersPreservesPurchaseHistory() throws Exception {
        UUID id=sale(tenant,main,customer,OrderStatus.COMPLETED,"10");
        mvc.perform(put("/api/contacts/customers/"+customer.getId()).with(user(owner)).contentType("application/json").content("{\"name\":\"Renamed customer\",\"phone\":\"0799999999\"}")).andExpect(status().isOk());flush();
        mvc.perform(patch("/api/contacts/customers/"+customer.getId()+"/status").with(user(owner)).param("status","INACTIVE")).andExpect(status().isOk());flush();
        mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(admin))).andExpect(jsonPath("$.name").value("Renamed customer")).andExpect(jsonPath("$.totalSpent").value(10));
        mvc.perform(get("/api/sales/orders/"+id).with(user(owner))).andExpect(jsonPath("$.customerName").value("Original sale name"));
        UUID old=sale(tenant,main,null,OrderStatus.COMPLETED,"5");link(owner,old,customer.getId());
        mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(owner))).andExpect(jsonPath("$.totalSpent").value(15));
    }
    @Test void directoryFiltersPhoneAndStatusTogetherAndSortsBySpending() throws Exception {
        sale(tenant,main,second,OrderStatus.COMPLETED,"30");second.setStatus(ContactStatus.INACTIVE);customers.saveAndFlush(second);
        mvc.perform(get("/api/contacts/customers").with(user(owner)).param("search","078765").param("status","ACTIVE")).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/contacts/customers").with(user(owner)).param("search","078765").param("status","INACTIVE")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/contacts/customers").with(user(owner)).param("sort","spending")).andExpect(jsonPath("$.content[0].id").value(second.getId().toString())).andExpect(jsonPath("$.content[0].totalSpent").value(30));
        mvc.perform(get("/api/contacts/customers").with(user(owner)).param("sort","unknown")).andExpect(status().isBadRequest());
    }
    @Test void historyAndUnlinkedSalesArePagedAndScoped() throws Exception {
        for(int i=0;i<11;i++)sale(tenant,main,customer,OrderStatus.COMPLETED,"1");
        UUID old=sale(tenant,main,null,OrderStatus.COMPLETED,"1");sale(other,foreignBranch,null,OrderStatus.COMPLETED,"100");
        mvc.perform(get("/api/contacts/customers/"+customer.getId()+"/sales").with(user(owner))).andExpect(jsonPath("$.content.length()").value(10)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/contacts/customers/"+customer.getId()+"/sales").with(user(owner)).param("page","1")).andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(get("/api/sales/unlinked-orders").with(user(owner))).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/sales/unlinked-orders").with(user(owner)).param("search",old.toString())).andExpect(jsonPath("$.content[0].id").value(old.toString()));
    }
    @Test void aCheckoutRetryCannotChangeTheLinkedCustomer() throws Exception {
        String key=UUID.randomUUID().toString(),body=checkout(main.getId(),customer.getId(),key);
        for(int i=0;i<2;i++) mvc.perform(post("/api/sales/checkout").with(user(staff)).contentType("application/json").content(body)).andExpect(status().isOk());flush();
        mvc.perform(post("/api/sales/checkout").with(user(staff)).contentType("application/json").content(checkout(main.getId(),second.getId(),key))).andExpect(status().isConflict());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM sales_orders WHERE tenant_id=?",Integer.class,tenant.getId()));
        mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(owner))).andExpect(jsonPath("$.totalSpent").value(10));
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentCheckoutRetriesRecordOneSaleAndOneCustomerPurchase() throws Exception {
        String request=checkout(main.getId(),customer.getId(),UUID.randomUUID().toString());
        assertEquals(List.of(200,200),parallel(()->checkoutStatus(request),()->checkoutStatus(request)));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM sales_orders WHERE tenant_id=?",Integer.class,tenant.getId()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM sales_payments WHERE tenant_id=?",Integer.class,tenant.getId()));
        mvc.perform(get("/api/contacts/customers/"+customer.getId()).with(user(owner))).andExpect(jsonPath("$.totalOrders").value(1)).andExpect(jsonPath("$.totalSpent").value(10));
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentHistoricalLinksCannotAssignASaleToTwoCustomers() throws Exception {
        UUID id=sale(tenant,main,null,OrderStatus.COMPLETED,"10");
        assertEquals(List.of(200,409),parallel(()->linkStatus(id,customer.getId()),()->linkStatus(id,second.getId())));
        assertEquals(0,new BigDecimal("10").compareTo(jdbc.queryForObject("SELECT coalesce(sum(total_amount),0) FROM sales_orders WHERE tenant_id=? AND customer_id IS NOT NULL",BigDecimal.class,tenant.getId())));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM security_audit_events WHERE tenant_id=? AND action='SALE_CUSTOMER_LINKED'",Integer.class,tenant.getId()));
    }
    @Test void databaseRejectsCrossTenantCustomerAssociations() {
        UUID id=sale(tenant,main,null,OrderStatus.COMPLETED,"10");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update("UPDATE sales_orders SET customer_id=? WHERE id=?",foreignCustomer.getId(),id));
    }
    int checkoutStatus(String body) throws Exception { return mvc.perform(post("/api/sales/checkout").with(user(staff)).contentType("application/json").content(body)).andReturn().getResponse().getStatus(); }
    int linkStatus(UUID id,UUID buyer) throws Exception { return mvc.perform(put("/api/sales/orders/"+id+"/customer").with(user(owner)).contentType("application/json").content("{\"customerId\":\""+buyer+"\"}")).andReturn().getResponse().getStatus(); }
    List<Integer> parallel(Callable<Integer> first,Callable<Integer> second) throws Exception {
        try(var executor=Executors.newFixedThreadPool(2)) {
            CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);List<Future<Integer>> futures=new ArrayList<>();
            for(var task:List.of(first,second))futures.add(executor.submit(()->{ready.countDown();if(!start.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Start timeout");return task.call();}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();List<Integer> results=new ArrayList<>();for(var future:futures)results.add(future.get(30,TimeUnit.SECONDS));Collections.sort(results);return results;
        }
    }
}
