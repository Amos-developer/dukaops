package com.dukaops.backend.purchase;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.branch.*;
import com.dukaops.backend.contact.*;
import com.dukaops.backend.product.*;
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
class PurchaseIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantRepository tenants;
    @Autowired TenantUserRepository users;
    @Autowired BranchRepository branches;
    @Autowired TenantUserBranchAssignmentRepository assignments;
    @Autowired SupplierRepository suppliers;
    @Autowired ProductRepository products;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    Tenant tenant,other;
    Branch main,hidden;
    Supplier supplier;
    Product product,second;
    TenantUserPrincipal owner,admin,manager,staff,outsider;
    @BeforeEach void setup() {
        tenant=tenants.saveAndFlush(new Tenant("Purchase tests","purchase-"+UUID.randomUUID()));
        other=tenants.saveAndFlush(new Tenant("Other business","other-"+UUID.randomUUID()));
        main=branches.saveAndFlush(new Branch(tenant,"Main","MAIN",true));
        hidden=branches.saveAndFlush(new Branch(tenant,"Hidden","HIDDEN",false));
        owner=account(tenant,UserRole.OWNER); admin=account(tenant,UserRole.ADMIN);
        manager=account(tenant,UserRole.MANAGER); staff=account(tenant,UserRole.STAFF); outsider=account(other,UserRole.OWNER);
        for (var actor:List.of(manager,staff)) assignments.saveAndFlush(new TenantUserBranchAssignment(tenant,users.findById(actor.getUserId()).orElseThrow(),main));
        supplier=suppliers.saveAndFlush(new Supplier(tenant,"Test wholesaler",null,null,null,null,null));
        product=products.saveAndFlush(new Product(tenant,"BUY-1","First item",null,BigDecimal.TEN,BigDecimal.ONE));
        second=products.saveAndFlush(new Product(tenant,"BUY-2","Second item",null,BigDecimal.TEN,BigDecimal.ONE));
    }
    TenantUserPrincipal account(Tenant business,UserRole role) {
        var user=users.saveAndFlush(new TenantUser(business,"Test "+role,UUID.randomUUID()+"@example.com","unused",role));
        return new TenantUserPrincipal(user.getId(),business.getId(),user.getEmail(),user.getPasswordHash(),role,true);
    }
    String body(UUID key, UUID branch,UUID supplierId,String items) {
        return "{\"requestKey\":\"%s\",\"branchId\":\"%s\",\"supplierId\":\"%s\",\"items\":%s}".formatted(key,branch,supplierId,items);
    }
    String line(UUID productId,String quantity,String cost) {
        return "{\"productId\":\"%s\",\"quantity\":%s,\"unitCost\":%s}".formatted(productId,quantity,cost);
    }
    UUID create(TenantUserPrincipal actor,Branch branch) throws Exception {
        UUID key=UUID.randomUUID();
        mvc.perform(post("/api/purchases").with(user(actor)).contentType("application/json").content(body(key,branch.getId(),supplier.getId(),"["+line(product.getId(),"10","2.50")+"]")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(25)).andExpect(jsonPath("$.status").value("ORDERED"));
        return jdbc.queryForObject("SELECT id FROM purchase_orders WHERE tenant_id=? AND request_key=?",UUID.class,tenant.getId(),key);
    }
    String receipt(UUID key,UUID productId,String quantity) {
        return "{\"requestKey\":\"%s\",\"items\":[{\"productId\":\"%s\",\"quantity\":%s}]}".formatted(key,productId,quantity);
    }
    String payment(UUID key,String amount) { return "{\"requestKey\":\"%s\",\"amount\":%s,\"method\":\"CASH\",\"reference\":\"Supplier payment\"}".formatted(key,amount); }
    void receive(TenantUserPrincipal actor,UUID id,UUID key,String quantity) throws Exception {
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(actor)).contentType("application/json").content(receipt(key,product.getId(),quantity))).andExpect(status().isOk());
        em.flush(); em.clear();
    }
    @Test void ownerAndAdminCreateOrdersWithoutChangingStock() throws Exception {
        create(owner,main); create(admin,main);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM stock_levels WHERE tenant_id=?",Integer.class,tenant.getId()));
    }
    @Test void partialThenFullDeliveryUpdatesStockAndHistoryExactlyOnce() throws Exception {
        UUID id=create(owner,main),key=UUID.randomUUID();
        receive(manager,id,key,"4"); receive(manager,id,key,"4");
        mvc.perform(get("/api/purchases/"+id).with(user(manager))).andExpect(jsonPath("$.status").value("PARTIAL")).andExpect(jsonPath("$.items[0].received").value(4)).andExpect(jsonPath("$.events.length()").value(1));
        receive(manager,id,UUID.randomUUID(),"6");
        mvc.perform(get("/api/purchases/"+id).with(user(manager))).andExpect(jsonPath("$.status").value("RECEIVED"));
        assertEquals(0,new BigDecimal("10").compareTo(jdbc.queryForObject("SELECT quantity FROM stock_levels WHERE tenant_id=? AND branch_id=? AND product_id=?",BigDecimal.class,tenant.getId(),main.getId(),product.getId())));
        assertEquals(2,jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE tenant_id=?",Integer.class,tenant.getId()));
    }
    @Test void paymentRetryDoesNotDoubleChargeAndOverpaymentIsRejected() throws Exception {
        UUID id=create(owner,main),key=UUID.randomUUID();
        for(int i=0;i<2;i++) mvc.perform(post("/api/purchases/"+id+"/payments").with(user(admin)).contentType("application/json").content(payment(key,"10"))).andExpect(status().isOk()).andExpect(jsonPath("$.paid").value(10)).andExpect(jsonPath("$.balance").value(15));
        mvc.perform(post("/api/purchases/"+id+"/payments").with(user(owner)).contentType("application/json").content(payment(UUID.randomUUID(),"16"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/purchases/"+id+"/payments").with(user(owner)).contentType("application/json").content(payment(key,"11"))).andExpect(status().isConflict());
    }
    @Test void managerReadsOnlyAssignedOrdersAndCannotCreatePayCancelOrReadContacts() throws Exception {
        UUID visible=create(owner,main),invisible=create(owner,hidden);
        mvc.perform(get("/api/purchases").with(user(manager))).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].id").value(visible.toString()));
        mvc.perform(get("/api/purchases").param("branchId",hidden.getId().toString()).with(user(manager))).andExpect(status().isForbidden());
        mvc.perform(get("/api/purchases/"+invisible).with(user(manager))).andExpect(status().isForbidden());
        mvc.perform(post("/api/purchases/"+invisible+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"1"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/purchases").with(user(manager)).contentType("application/json").content(body(UUID.randomUUID(),main.getId(),supplier.getId(),"["+line(product.getId(),"1","2")+"]"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/purchases/"+visible+"/payments").with(user(manager)).contentType("application/json").content(payment(UUID.randomUUID(),"1"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/purchases/"+visible+"/cancel").with(user(manager))).andExpect(status().isForbidden());
        mvc.perform(get("/api/contacts/suppliers").with(user(manager))).andExpect(status().isForbidden());
    }
    @Test void staffAndAnonymousHaveNoPurchaseAccess() throws Exception {
        UUID id=create(owner,main);
        mvc.perform(get("/api/purchases").with(user(staff))).andExpect(status().isForbidden());
        mvc.perform(get("/api/purchases/"+id).with(user(staff))).andExpect(status().isForbidden());
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(staff)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"1"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/purchases").with(anonymous())).andExpect(status().isUnauthorized());
    }
    @Test void anotherBusinessCannotReadReceiveOrPayAnOrder() throws Exception {
        UUID id=create(owner,main);
        mvc.perform(get("/api/purchases").with(user(outsider))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/purchases/"+id).with(user(outsider))).andExpect(status().isNotFound());
        mvc.perform(post("/api/purchases/"+id+"/payments").with(user(outsider)).contentType("application/json").content(payment(UUID.randomUUID(),"1"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(outsider)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"1"))).andExpect(status().isNotFound());
    }
    @Test void duplicateCreateReturnsSameOrderAndChangedPayloadConflicts() throws Exception {
        UUID key=UUID.randomUUID(); String payload=body(key,main.getId(),supplier.getId(),"["+line(product.getId(),"10","2")+"]");
        for(int i=0;i<2;i++) mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(payload)).andExpect(status().isOk());
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM purchase_orders WHERE tenant_id=?",Integer.class,tenant.getId()));
        mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(body(key,main.getId(),supplier.getId(),"["+line(product.getId(),"11","2")+"]"))).andExpect(status().isConflict());
    }
    @Test void invalidAndOverReceiptsLeaveStockUnchanged() throws Exception {
        UUID id=create(owner,main);
        for(String quantity:List.of("11","0","-1","0.0001")) mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),quantity))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),second.getId(),"1"))).andExpect(status().isBadRequest());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM stock_levels WHERE tenant_id=?",Integer.class,tenant.getId()));
    }
    @Test void cancellationIsAllowedOnlyBeforeReceivingOrPaying() throws Exception {
        UUID id=create(owner,main);
        mvc.perform(post("/api/purchases/"+id+"/cancel").with(user(admin))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"1"))).andExpect(status().isConflict());
        mvc.perform(post("/api/purchases/"+id+"/payments").with(user(owner)).contentType("application/json").content(payment(UUID.randomUUID(),"1"))).andExpect(status().isConflict());
        UUID received=create(owner,main); receive(manager,received,UUID.randomUUID(),"1");
        mvc.perform(post("/api/purchases/"+received+"/cancel").with(user(owner))).andExpect(status().isConflict());
        UUID paid=create(owner,main);
        mvc.perform(post("/api/purchases/"+paid+"/payments").with(user(owner)).contentType("application/json").content(payment(UUID.randomUUID(),"1"))).andExpect(status().isOk());
        mvc.perform(post("/api/purchases/"+paid+"/cancel").with(user(owner))).andExpect(status().isConflict());
    }
    @Test void foreignSupplierProductAndBranchCannotBeUsed() throws Exception {
        var foreignSupplier=suppliers.saveAndFlush(new Supplier(other,"Foreign",null,null,null,null,null));
        var foreignProduct=products.saveAndFlush(new Product(other,"FOREIGN","Foreign item",null,BigDecimal.TEN,BigDecimal.ONE));
        var foreignBranch=branches.saveAndFlush(new Branch(other,"Foreign","FOREIGN",true));
        mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),main.getId(),foreignSupplier.getId(),"["+line(product.getId(),"1","2")+"]"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),main.getId(),supplier.getId(),"["+line(foreignProduct.getId(),"1","2")+"]"))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),foreignBranch.getId(),supplier.getId(),"["+line(product.getId(),"1","2")+"]"))).andExpect(status().isNotFound());
    }
    @Test void invalidLinesAreRejectedAndRoundingIsExplicit() throws Exception {
        for(String lines:List.of("[]","[null]","["+line(product.getId(),"0","1")+"]","["+line(product.getId(),"1","-1")+"]","["+line(product.getId(),"1","1.001")+"]","["+line(product.getId(),"1","1")+","+line(product.getId(),"2","1")+"]"))
            mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),main.getId(),supplier.getId(),lines))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/purchases").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),main.getId(),supplier.getId(),"["+line(product.getId(),"0.333","1.50")+"]"))).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0.50));
    }
    @Test void purchasedProductsKeepTheirHistoryAndCannotBeDeleted() throws Exception {
        create(owner,main);
        mvc.perform(delete("/api/products/"+product.getId()).with(user(owner))).andExpect(status().isConflict());
        assertTrue(products.existsById(product.getId()));
    }
    @Test void aChangedReceiptRetryIsRejectedAndSuspendedBranchesCannotReceive() throws Exception {
        UUID id=create(owner,main),key=UUID.randomUUID(); receive(manager,id,key,"2");
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(key,product.getId(),"3")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Retry key already used for a different operation."));
        var branch=branches.findById(main.getId()).orElseThrow(); branch.updateStatus(BranchStatus.SUSPENDED); branches.saveAndFlush(branch);
        mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"1"))).andExpect(status().isBadRequest());
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentReceiptsAndPaymentsCannotDuplicateOrExceedTheOrder() throws Exception {
        UUID id=create(owner,main),key=UUID.randomUUID();
        assertEquals(List.of(200,200),parallelStatuses(
                ()->mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(key,product.getId(),"4"))).andReturn().getResponse().getStatus(),
                ()->mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(key,product.getId(),"4"))).andReturn().getResponse().getStatus()));
        assertEquals(List.of(200,400),parallelStatuses(
                ()->mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"4"))).andReturn().getResponse().getStatus(),
                ()->mvc.perform(post("/api/purchases/"+id+"/receipts").with(user(manager)).contentType("application/json").content(receipt(UUID.randomUUID(),product.getId(),"4"))).andReturn().getResponse().getStatus()));
        assertEquals(List.of(200,400),parallelStatuses(
                ()->mvc.perform(post("/api/purchases/"+id+"/payments").with(user(admin)).contentType("application/json").content(payment(UUID.randomUUID(),"25"))).andReturn().getResponse().getStatus(),
                ()->mvc.perform(post("/api/purchases/"+id+"/payments").with(user(owner)).contentType("application/json").content(payment(UUID.randomUUID(),"25"))).andReturn().getResponse().getStatus()));
        mvc.perform(get("/api/purchases/"+id).with(user(owner))).andExpect(jsonPath("$.paid").value(25)).andExpect(jsonPath("$.items[0].received").value(8)).andExpect(jsonPath("$.events.length()").value(3));
        assertEquals(0,new BigDecimal("8").compareTo(jdbc.queryForObject("SELECT quantity FROM stock_levels WHERE tenant_id=? AND branch_id=? AND product_id=?",BigDecimal.class,tenant.getId(),main.getId(),product.getId())));
    }
    List<Integer> parallelStatuses(Callable<Integer> first,Callable<Integer> second) throws Exception {
        try(var executor=Executors.newFixedThreadPool(2)) {
            CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);
            List<Future<Integer>> futures=new ArrayList<>();
            for(var action:List.of(first,second)) futures.add(executor.submit(()->{ ready.countDown(); if(!start.await(10,TimeUnit.SECONDS)) throw new IllegalStateException("Start timeout"); return action.call(); }));
            assertTrue(ready.await(10,TimeUnit.SECONDS)); start.countDown();
            List<Integer> statuses=new ArrayList<>();
            for(var future:futures) statuses.add(future.get(30,TimeUnit.SECONDS));
            Collections.sort(statuses); return statuses;
        }
    }
}
