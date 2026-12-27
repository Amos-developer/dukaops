package com.dukaops.backend.transfer;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.branch.*;
import com.dukaops.backend.branch.inventory.StockLevel;
import com.dukaops.backend.branch.inventory.repository.StockLevelRepository;
import com.dukaops.backend.product.*;
import com.dukaops.backend.tenant.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @Transactional
class TransferIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantRepository tenants;
    @Autowired TenantUserRepository users;
    @Autowired BranchRepository branches;
    @Autowired TenantUserBranchAssignmentRepository assignments;
    @Autowired ProductRepository products;
    @Autowired StockLevelRepository stock;
    @Autowired JdbcTemplate jdbc;
    Tenant tenant,other;
    Branch from,to,hidden;
    Product product,second;
    TenantUserPrincipal owner,admin,sourceManager,destinationManager,unassigned,staff,outsider;
    @BeforeEach void setup() {
        tenant=tenants.saveAndFlush(new Tenant("Transfer test","transfers-"+UUID.randomUUID()));
        other=tenants.saveAndFlush(new Tenant("Other tenant","other-"+UUID.randomUUID()));
        from=branches.saveAndFlush(new Branch(tenant,"Source","SOURCE",true));
        to=branches.saveAndFlush(new Branch(tenant,"Destination","DEST",false));
        hidden=branches.saveAndFlush(new Branch(tenant,"Hidden","HIDDEN",false));
        owner=account(tenant,UserRole.OWNER);admin=account(tenant,UserRole.ADMIN);
        sourceManager=account(tenant,UserRole.MANAGER);destinationManager=account(tenant,UserRole.MANAGER);
        unassigned=account(tenant,UserRole.MANAGER);staff=account(tenant,UserRole.STAFF);outsider=account(other,UserRole.OWNER);
        assign(sourceManager,from);assign(destinationManager,to);assign(staff,from);
        product=products.saveAndFlush(new Product(tenant,"TR-1","Transfer product",null,BigDecimal.TEN,BigDecimal.ONE));
        second=products.saveAndFlush(new Product(tenant,"TR-2","Second product",null,BigDecimal.TEN,BigDecimal.ONE));
        level(from,product,"30");level(from,second,"30");
    }
    TenantUserPrincipal account(Tenant business,UserRole role) {
        var member=users.saveAndFlush(new TenantUser(business,"Test "+role,UUID.randomUUID()+"@example.com","unused",role));
        return new TenantUserPrincipal(member.getId(),business.getId(),member.getEmail(),member.getPasswordHash(),role,true);
    }
    void assign(TenantUserPrincipal actor,Branch branch) { assignments.saveAndFlush(new TenantUserBranchAssignment(tenant,users.findById(actor.getUserId()).orElseThrow(),branch)); }
    void level(Branch branch,Product item,String quantity) { var value=new StockLevel(tenant,branch,item,BigDecimal.ONE);value.applyQuantityChange(new BigDecimal(quantity));stock.saveAndFlush(value); }
    String item(UUID id,String quantity) { return "{\"productId\":\"%s\",\"quantity\":%s}".formatted(id,quantity); }
    String body(UUID key,UUID source,UUID destination,String items) { return "{\"requestKey\":\"%s\",\"sourceBranchId\":\"%s\",\"destinationBranchId\":\"%s\",\"items\":%s}".formatted(key,source,destination,items); }
    UUID create(TenantUserPrincipal actor,Branch source,Branch destination,String quantity) throws Exception {
        UUID key=UUID.randomUUID();
        mvc.perform(post("/api/transfers").with(user(actor)).contentType("application/json").content(body(key,source.getId(),destination.getId(),"["+item(product.getId(),quantity)+"]"))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REQUESTED"));
        return jdbc.queryForObject("SELECT id FROM stock_transfers WHERE tenant_id=? AND request_key=?",UUID.class,tenant.getId(),key);
    }
    String action(UUID key) { return "{\"requestKey\":\""+key+"\"}"; }
    void act(TenantUserPrincipal actor,UUID id,String action) throws Exception { mvc.perform(post("/api/transfers/"+id+"/"+action).with(user(actor)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isOk()); }
    String receipt(UUID key,String quantity) { return "{\"requestKey\":\"%s\",\"items\":[%s],\"notes\":\"Delivered to receiving desk\"}".formatted(key,item(product.getId(),quantity)); }
    void receive(TenantUserPrincipal actor,UUID id,UUID key,String quantity) throws Exception { mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(actor)).contentType("application/json").content(receipt(key,quantity))).andExpect(status().isOk()); }
    BigDecimal quantity(Branch branch) { var rows=jdbc.queryForList("SELECT quantity FROM stock_levels WHERE tenant_id=? AND branch_id=? AND product_id=?",tenant.getId(),branch.getId(),product.getId());return rows.isEmpty()?BigDecimal.ZERO:(BigDecimal)rows.getFirst().get("quantity"); }
    void quantities(String source,String destination) { assertEquals(0,new BigDecimal(source).compareTo(quantity(from)));assertEquals(0,new BigDecimal(destination).compareTo(quantity(to))); }
    @Test void fullLifecycleSeparatesApprovalDispatchAndPartialReceiving() throws Exception {
        UUID id=create(sourceManager,from,to,"10"); quantities("30","0");
        act(admin,id,"approve");quantities("30","0");act(sourceManager,id,"dispatch");quantities("20","0");
        UUID key=UUID.randomUUID(); receive(destinationManager,id,key,"4");receive(destinationManager,id,key,"4");quantities("20","4");
        mvc.perform(get("/api/transfers/"+id).with(user(destinationManager))).andExpect(jsonPath("$.status").value("PARTIAL")).andExpect(jsonPath("$.items[0].received").value(4));
        receive(destinationManager,id,UUID.randomUUID(),"6");quantities("20","10");
        mvc.perform(get("/api/transfers/"+id).with(user(owner))).andExpect(jsonPath("$.status").value("RECEIVED")).andExpect(jsonPath("$.events.length()").value(5));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE tenant_id=? AND reference=?",Integer.class,tenant.getId(),"TR-"+id));
        assertEquals(0,new BigDecimal("30").compareTo(quantity(from).add(quantity(to))));
    }
    @Test void ownerAndAdminManageBothEndsAndOnlyTheyCanApprove() throws Exception {
        for(var actor:List.of(owner,admin)) {
            UUID id=create(actor,from,to,"2");act(actor,id,"approve");act(actor,id,"dispatch");receive(actor,id,UUID.randomUUID(),"2");
        }
        UUID id=create(sourceManager,from,to,"1");
        mvc.perform(post("/api/transfers/"+id+"/approve").with(user(sourceManager)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
    }
    @Test void managerAccessDependsOnSourceAndDestination() throws Exception {
        UUID id=create(sourceManager,from,to,"5");
        mvc.perform(get("/api/transfers/"+id).with(user(sourceManager))).andExpect(jsonPath("$.permissions.canApprove").value(false)).andExpect(jsonPath("$.permissions.canCancel").value(true));
        mvc.perform(get("/api/transfers/"+id).with(user(destinationManager))).andExpect(status().isOk()).andExpect(jsonPath("$.permissions.canCancel").value(false));
        mvc.perform(get("/api/transfers/"+id).with(user(unassigned))).andExpect(status().isForbidden());
        mvc.perform(post("/api/transfers").with(user(destinationManager)).contentType("application/json").content(body(UUID.randomUUID(),from.getId(),to.getId(),"["+item(product.getId(),"1")+"]"))).andExpect(status().isForbidden());
        act(owner,id,"approve");
        mvc.perform(post("/api/transfers/"+id+"/dispatch").with(user(destinationManager)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isForbidden());
        act(sourceManager,id,"dispatch");
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(sourceManager)).contentType("application/json").content(receipt(UUID.randomUUID(),"1"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/transfers/"+id).with(user(destinationManager))).andExpect(jsonPath("$.permissions.canReceive").value(true));
    }
    @Test void optionsExposeOnlyAssignedSourceStockAndMinimalDestinationNames() throws Exception {
        mvc.perform(get("/api/transfers/options").with(user(sourceManager)).param("sourceBranchId",from.getId().toString())).andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceBranches.length()").value(1)).andExpect(jsonPath("$.destinationBranches.length()").value(3))
                .andExpect(jsonPath("$.destinationBranches[0].quantity").doesNotExist()).andExpect(jsonPath("$.products[0].unitCost").doesNotExist());
        mvc.perform(get("/api/transfers/options").with(user(sourceManager)).param("sourceBranchId",to.getId().toString())).andExpect(status().isForbidden());
        mvc.perform(get("/api/transfers/options").with(user(unassigned))).andExpect(jsonPath("$.sourceBranches.length()").value(0)).andExpect(jsonPath("$.products.length()").value(0));
    }
    @Test void staffAndAnonymousCannotUseAnyTransferEndpoint() throws Exception {
        UUID id=create(owner,from,to,"5");
        for(String path:List.of("/api/transfers","/api/transfers/options","/api/transfers/"+id)) mvc.perform(get(path).with(user(staff))).andExpect(status().isForbidden());
        for(String action:List.of("approve","dispatch","cancel","receipts")) mvc.perform(post("/api/transfers/"+id+"/"+action).with(user(staff)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/transfers").with(user(staff)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/transfers").with(anonymous())).andExpect(status().isUnauthorized());
    }
    @Test void tenantIsolationAppliesToReadsActionsAndCreation() throws Exception {
        UUID id=create(owner,from,to,"5");
        mvc.perform(get("/api/transfers").with(user(outsider))).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/transfers/"+id).with(user(outsider))).andExpect(status().isNotFound());
        for(String operation:List.of("approve","dispatch","cancel")) mvc.perform(post("/api/transfers/"+id+"/"+operation).with(user(outsider)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isNotFound());
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(outsider)).contentType("application/json").content(receipt(UUID.randomUUID(),"1"))).andExpect(status().isNotFound());
        var foreign=branches.saveAndFlush(new Branch(other,"Foreign","FOREIGN",true));
        mvc.perform(post("/api/transfers").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),from.getId(),foreign.getId(),"["+item(product.getId(),"1")+"]"))).andExpect(status().isBadRequest());
    }
    @Test void createAndActionRetriesDoNotDuplicateStockAndRejectChangedPayloads() throws Exception {
        UUID key=UUID.randomUUID();String request=body(key,from.getId(),to.getId(),"["+item(product.getId(),"5")+"]");
        for(int i=0;i<2;i++) mvc.perform(post("/api/transfers").with(user(owner)).contentType("application/json").content(request)).andExpect(status().isOk());
        UUID id=jdbc.queryForObject("SELECT id FROM stock_transfers WHERE tenant_id=? AND request_key=?",UUID.class,tenant.getId(),key);
        mvc.perform(post("/api/transfers").with(user(owner)).contentType("application/json").content(body(key,from.getId(),to.getId(),"["+item(product.getId(),"6")+"]"))).andExpect(status().isConflict());
        for(String operation:List.of("approve","dispatch")) { UUID actionKey=UUID.randomUUID();for(int i=0;i<2;i++) mvc.perform(post("/api/transfers/"+id+"/"+operation).with(user(owner)).contentType("application/json").content(action(actionKey))).andExpect(status().isOk()); }
        UUID receiveKey=UUID.randomUUID();receive(owner,id,receiveKey,"2");receive(owner,id,receiveKey,"2");quantities("25","2");
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(owner)).contentType("application/json").content(receipt(receiveKey,"3"))).andExpect(status().isConflict());
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(owner)).contentType("application/json").content(receipt(key,"1"))).andExpect(status().isConflict());
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void dispatchRechecksStockAndRollsBackEveryLineOnShortage() throws Exception {
        UUID key=UUID.randomUUID();
        mvc.perform(post("/api/transfers").with(user(owner)).contentType("application/json").content(body(key,from.getId(),to.getId(),"["+item(product.getId(),"5")+","+item(second.getId(),"5")+"]"))).andExpect(status().isOk());
        UUID id=jdbc.queryForObject("SELECT id FROM stock_transfers WHERE tenant_id=? AND request_key=?",UUID.class,tenant.getId(),key);act(owner,id,"approve");
        jdbc.update("UPDATE stock_levels SET quantity=0 WHERE tenant_id=? AND branch_id=? AND product_id=?",tenant.getId(),from.getId(),second.getId());
        mvc.perform(post("/api/transfers/"+id+"/dispatch").with(user(sourceManager)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isBadRequest());
        quantities("30","0");
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE tenant_id=?",Integer.class,tenant.getId()));
        mvc.perform(get("/api/transfers/"+id).with(user(owner))).andExpect(jsonPath("$.status").value("APPROVED"));
    }
    @Test void cancellationIsRestrictedToPendingRequestsAndAuthorisedManagers() throws Exception {
        UUID own=create(sourceManager,from,to,"2");act(sourceManager,own,"cancel");quantities("30","0");
        UUID otherRequest=create(owner,from,to,"2");
        mvc.perform(post("/api/transfers/"+otherRequest+"/cancel").with(user(sourceManager)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isForbidden());
        UUID approved=create(sourceManager,from,to,"2");act(owner,approved,"approve");
        mvc.perform(post("/api/transfers/"+approved+"/cancel").with(user(sourceManager)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isConflict());
        act(admin,approved,"cancel");
        UUID sent=create(owner,from,to,"2");act(owner,sent,"approve");act(owner,sent,"dispatch");
        mvc.perform(post("/api/transfers/"+sent+"/cancel").with(user(owner)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isConflict());
    }
    @Test void invalidQuantitiesProductsBranchesAndStateTransitionsAreRejected() throws Exception {
        for(String items:List.of("[]","[null]","["+item(product.getId(),"0")+"]","["+item(product.getId(),"-1")+"]","["+item(product.getId(),"0.0001")+"]","["+item(UUID.randomUUID(),"1")+"]","["+item(product.getId(),"31")+"]","["+item(product.getId(),"1")+","+item(product.getId(),"2")+"]"))
            mvc.perform(post("/api/transfers").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),from.getId(),to.getId(),items))).andExpect(status().isBadRequest());
        mvc.perform(post("/api/transfers").with(user(owner)).contentType("application/json").content(body(UUID.randomUUID(),from.getId(),from.getId(),"["+item(product.getId(),"1")+"]"))).andExpect(status().isBadRequest());
        UUID id=create(owner,from,to,"5");
        mvc.perform(post("/api/transfers/"+id+"/dispatch").with(user(owner)).contentType("application/json").content(action(UUID.randomUUID()))).andExpect(status().isConflict());
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(owner)).contentType("application/json").content(receipt(UUID.randomUUID(),"1"))).andExpect(status().isConflict());
    }
    @Test void receiptsCannotExceedDispatchedQuantitiesOrUseUnlistedProducts() throws Exception {
        UUID id=create(owner,from,to,"5");act(owner,id,"approve");act(sourceManager,id,"dispatch");
        for(String quantity:List.of("6","0","-1","0.0001")) mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(destinationManager)).contentType("application/json").content(receipt(UUID.randomUUID(),quantity))).andExpect(status().isBadRequest());
        String unlisted="{\"requestKey\":\"%s\",\"items\":[%s]}".formatted(UUID.randomUUID(),item(second.getId(),"1"));
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(destinationManager)).contentType("application/json").content(unlisted)).andExpect(status().isBadRequest());quantities("25","0");
    }
    @Test void managerListFiltersAndSummaryStayWithinAssignedBranches() throws Exception {
        UUID visible=create(owner,from,to,"1");level(hidden,product,"20");create(owner,hidden,to,"1");
        mvc.perform(get("/api/transfers").with(user(sourceManager))).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.content[0].id").value(visible.toString())).andExpect(jsonPath("$.summary.awaitingApproval").value(1));
        mvc.perform(get("/api/transfers").with(user(destinationManager))).andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/transfers").with(user(sourceManager)).param("branchId",hidden.getId().toString())).andExpect(status().isForbidden());
        mvc.perform(get("/api/transfers").with(user(owner)).param("search","Hidden")).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/transfers").with(user(owner)).param("status","RECEIVED")).andExpect(jsonPath("$.totalElements").value(0));
    }
    @Test void transferHistoryProtectsProductDeletion() throws Exception {
        create(owner,from,to,"1");mvc.perform(delete("/api/products/"+product.getId()).with(user(owner))).andExpect(status().isConflict());
        assertTrue(products.existsById(product.getId()));
    }
    @Test void suspendedDestinationsCannotReceiveAndArchivedDispatchedProductsCanArrive() throws Exception {
        UUID id=create(owner,from,to,"5");act(owner,id,"approve");act(owner,id,"dispatch");
        jdbc.update("UPDATE branches SET status='SUSPENDED' WHERE id=?",to.getId());
        mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(destinationManager)).contentType("application/json").content(receipt(UUID.randomUUID(),"5"))).andExpect(status().isBadRequest());
        jdbc.update("UPDATE branches SET status='ACTIVE' WHERE id=?",to.getId());jdbc.update("UPDATE products SET status='INACTIVE' WHERE id=?",product.getId());
        receive(destinationManager,id,UUID.randomUUID(),"5");quantities("25","5");
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentDispatchAndReceiptProtectStockAndRetries() throws Exception {
        UUID first=create(owner,from,to,"25"),secondTransfer=create(owner,from,to,"25");act(owner,first,"approve");act(owner,secondTransfer,"approve");
        var results=parallel(()->dispatchStatus(first),()->dispatchStatus(secondTransfer));assertEquals(List.of(200,400),results);quantities("5","0");
        UUID sent=jdbc.queryForObject("SELECT id FROM stock_transfers WHERE tenant_id=? AND status='IN_TRANSIT'",UUID.class,tenant.getId());
        UUID key=UUID.randomUUID();assertEquals(List.of(200,200),parallel(()->receiptStatus(sent,key,"10"),()->receiptStatus(sent,key,"10")));quantities("5","10");
        assertEquals(List.of(200,400),parallel(()->receiptStatus(sent,UUID.randomUUID(),"10"),()->receiptStatus(sent,UUID.randomUUID(),"10")));quantities("5","20");
        mvc.perform(get("/api/transfers/"+sent).with(user(owner))).andExpect(jsonPath("$.status").value("PARTIAL")).andExpect(jsonPath("$.items[0].received").value(20));
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void reverseTransfersUseConsistentBranchLocks() throws Exception {
        level(to,product,"30");UUID forward=create(owner,from,to,"5"),reverse=create(owner,to,from,"5");act(owner,forward,"approve");act(owner,reverse,"approve");
        assertEquals(List.of(200,200),parallel(()->dispatchStatus(forward),()->dispatchStatus(reverse)));
        assertEquals(List.of(200,200),parallel(()->receiptStatus(forward,UUID.randomUUID(),"5"),()->receiptStatus(reverse,UUID.randomUUID(),"5")));quantities("30","30");
    }
    int dispatchStatus(UUID id) throws Exception { return mvc.perform(post("/api/transfers/"+id+"/dispatch").with(user(owner)).contentType("application/json").content(action(UUID.randomUUID()))).andReturn().getResponse().getStatus(); }
    int receiptStatus(UUID id,UUID key,String quantity) throws Exception { return mvc.perform(post("/api/transfers/"+id+"/receipts").with(user(owner)).contentType("application/json").content(receipt(key,quantity))).andReturn().getResponse().getStatus(); }
    List<Integer> parallel(Callable<Integer> first,Callable<Integer> second) throws Exception {
        try(var executor=Executors.newFixedThreadPool(2)) {
            CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);List<Future<Integer>> pending=new ArrayList<>();
            for(var task:List.of(first,second)) pending.add(executor.submit(()->{ready.countDown();if(!start.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Start timeout");return task.call();}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();List<Integer> result=new ArrayList<>();
            for(var future:pending)result.add(future.get(30,TimeUnit.SECONDS));Collections.sort(result);return result;
        }
    }
}
