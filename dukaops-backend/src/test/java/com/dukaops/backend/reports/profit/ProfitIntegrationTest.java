package com.dukaops.backend.reports.profit;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @Transactional
class ProfitIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantRepository tenants;
    @Autowired TenantUserRepository users;
    @Autowired BranchRepository branches;
    @Autowired TenantUserBranchAssignmentRepository assignments;
    @Autowired ProductRepository products;
    @Autowired StockLevelRepository stock;
    @Autowired SalesOrderRepository orders;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    Tenant tenant,other;Branch main,hidden,foreignBranch;Product product;
    TenantUserPrincipal owner,admin,manager,staff,outsider;
    final String base="/api/reports/profit";
    @BeforeEach void setup() {
        tenant=tenants.saveAndFlush(new Tenant("Profit test","profit-"+UUID.randomUUID()));
        other=tenants.saveAndFlush(new Tenant("Other profit","other-profit-"+UUID.randomUUID()));
        main=branches.saveAndFlush(new Branch(tenant,"Main","MAIN",true));
        hidden=branches.saveAndFlush(new Branch(tenant,"Second","SECOND",false));
        foreignBranch=branches.saveAndFlush(new Branch(other,"Foreign","FOREIGN",true));
        owner=account(tenant,UserRole.OWNER);admin=account(tenant,UserRole.ADMIN);manager=account(tenant,UserRole.MANAGER);staff=account(tenant,UserRole.STAFF);outsider=account(other,UserRole.OWNER);
        assignments.saveAndFlush(new TenantUserBranchAssignment(tenant,users.findById(manager.getUserId()).orElseThrow(),main));
        product=products.saveAndFlush(new Product(tenant,"PROFIT","Profit item",null,BigDecimal.TEN,new BigDecimal("4")));
        var level=new StockLevel(tenant,main,product,BigDecimal.ONE);level.applyQuantityChange(new BigDecimal("100"));stock.saveAndFlush(level);
    }
    TenantUserPrincipal account(Tenant business,UserRole role) {
        var member=users.saveAndFlush(new TenantUser(business,"Test "+role,UUID.randomUUID()+"@example.com","unused",role));
        return new TenantUserPrincipal(member.getId(),business.getId(),member.getEmail(),member.getPasswordHash(),role,true);
    }
    MockHttpServletRequestBuilder range(String path,TenantUserPrincipal actor,UUID branch) {
        var request=get(base+path).with(user(actor)).param("from","2020-01-01").param("to","2020-01-31");
        if(branch!=null)request.param("branchId",branch.toString());return request;
    }
    UUID sale(Branch branch,OrderStatus status,String total,String instant) {
        var order=new SalesOrder(tenant,branch,users.findById(owner.getUserId()).orElseThrow(),null,null,status,new BigDecimal(total),UUID.randomUUID().toString());
        orders.saveAndFlush(order);jdbc.update("UPDATE sales_orders SET created_at=? WHERE id=?",Timestamp.from(Instant.parse(instant)),order.getId());return order.getId();
    }
    UUID item(UUID order,String quantity,String unitCost) {
        UUID id=UUID.randomUUID();BigDecimal cost=unitCost==null?null:new BigDecimal(unitCost);
        jdbc.update("INSERT INTO sales_order_items(id,tenant_id,order_id,product_id,quantity,unit_price,line_total,unit_cost,cost_total) VALUES (?,?,?,?,?,10,?,?,?)",id,tenant.getId(),order,product.getId(),new BigDecimal(quantity),new BigDecimal(quantity).multiply(BigDecimal.TEN),cost,cost==null?null:cost.multiply(new BigDecimal(quantity)).setScale(2,java.math.RoundingMode.HALF_UP));return id;
    }
    String expense(UUID branch,String amount,String key) {
        return "{\"requestKey\":\"%s\",\"branchId\":\"%s\",\"incurredOn\":\"2020-01-10\",\"category\":\"RENT\",\"description\":\"Office rent\",\"amount\":%s}".formatted(key,branch,amount);
    }
    String createExpense(TenantUserPrincipal actor,String body) throws Exception {
        return mvc.perform(post(base+"/expenses").with(user(actor)).contentType("application/json").content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
    UUID expenseId() {return jdbc.queryForObject("SELECT id FROM branch_expenses WHERE tenant_id=?",UUID.class,tenant.getId());}
    String cost(String value){return "{\"unitCost\":"+value+",\"reason\":\"Verified original invoice INV-1\"}";}
    @Test void totalsCountSalesOnceAndIncludeExpenseOnlyBranchesAndLosses() throws Exception {
        UUID sale=sale(main,OrderStatus.COMPLETED,"30","2020-01-10T10:00:00Z");item(sale,"1","4");item(sale,"2","3");
        createExpense(owner,expense(main.getId(),"3",UUID.randomUUID().toString()));createExpense(admin,expense(main.getId(),"2",UUID.randomUUID().toString()));
        createExpense(owner,expense(hidden.getId(),"7",UUID.randomUUID().toString()));
        sale(main,OrderStatus.CANCELLED,"999","2020-01-10T10:00:00Z");sale(main,OrderStatus.PENDING,"999","2020-01-10T10:00:00Z");
        mvc.perform(range("",owner,null)).andExpect(status().isOk()).andExpect(jsonPath("$.summary.sales").value(30)).andExpect(jsonPath("$.summary.costOfGoods").value(10)).andExpect(jsonPath("$.summary.expenses").value(12)).andExpect(jsonPath("$.summary.profit").value(8)).andExpect(jsonPath("$.summary.completedSales").value(1)).andExpect(jsonPath("$.branches.length()").value(2)).andExpect(jsonPath("$.branches[1].profit").value(-7)).andExpect(jsonPath("$.branches[1].profitMargin").isEmpty());
    }
    @Test void checkoutSnapshotsCostAndCatalogueChangesDoNotRewriteIt() throws Exception {
        String checkout="{\"branchId\":\"%s\",\"idempotencyKey\":\"%s\",\"paymentMethod\":\"CASH\",\"items\":[{\"productId\":\"%s\",\"quantity\":2.125}]}".formatted(main.getId(),UUID.randomUUID(),product.getId());
        mvc.perform(post("/api/sales/checkout").with(user(owner)).contentType("application/json").content(checkout)).andExpect(status().isOk());
        em.flush();em.clear();assertEquals(0,new BigDecimal("8.50").compareTo(jdbc.queryForObject("SELECT cost_total FROM sales_order_items WHERE tenant_id=?",BigDecimal.class,tenant.getId())));
        jdbc.update("UPDATE products SET cost_price=99 WHERE id=?",product.getId());
        jdbc.update("UPDATE sales_orders SET created_at='2020-01-10T10:00:00Z' WHERE tenant_id=?",tenant.getId());
        mvc.perform(range("",owner,null)).andExpect(jsonPath("$.summary.costOfGoods").value(8.5)).andExpect(jsonPath("$.summary.profit").value(12.75));
    }
    @Test void missingHistoricalCostsAndMissingItemsNeverCountAsZero() throws Exception {
        UUID known=sale(main,OrderStatus.COMPLETED,"20","2020-01-10T10:00:00Z");item(known,"2","4");
        UUID unknown=sale(main,OrderStatus.COMPLETED,"10","2020-01-11T10:00:00Z");item(unknown,"1",null);
        sale(hidden,OrderStatus.COMPLETED,"9","2020-01-12T10:00:00Z");
        mvc.perform(range("",owner,null)).andExpect(jsonPath("$.summary.sales").value(39)).andExpect(jsonPath("$.summary.knownCostOfGoods").value(8)).andExpect(jsonPath("$.summary.costOfGoods").isEmpty()).andExpect(jsonPath("$.summary.profit").isEmpty()).andExpect(jsonPath("$.summary.uncostedSales").value(2)).andExpect(jsonPath("$.summary.missingCostLines").value(1)).andExpect(jsonPath("$.summary.ordersWithoutItems").value(1));
        mvc.perform(range("/missing-costs",owner,null)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
    }
    @Test void verifiedHistoricalCostsAreAuditedIdempotentAndImmutable() throws Exception {
        UUID sale=sale(main,OrderStatus.COMPLETED,"10","2020-01-10T10:00:00Z"),id=item(sale,"1.005",null);
        for(var actor:List.of(owner,admin))mvc.perform(put(base+"/costs/"+id).with(user(actor)).contentType("application/json").content(cost("1"))).andExpect(status().isOk()).andExpect(jsonPath("$.costTotal").value(1.01));
        mvc.perform(put(base+"/costs/"+id).with(user(owner)).contentType("application/json").content(cost("2"))).andExpect(status().isConflict());
        mvc.perform(range("",owner,main.getId())).andExpect(jsonPath("$.summary.profit").value(8.99));
        em.flush();
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM security_audit_events WHERE tenant_id=? AND action='SALE_COST_RECORDED'",Integer.class,tenant.getId()));
    }
    @Test void genuineZeroCostIsCompleteAndDatabaseRejectsOverwrites() throws Exception {
        UUID id=item(sale(main,OrderStatus.COMPLETED,"10","2020-01-10T10:00:00Z"),"1",null);
        mvc.perform(put(base+"/costs/"+id).with(user(owner)).contentType("application/json").content(cost("0"))).andExpect(status().isOk());
        mvc.perform(range("",owner,null)).andExpect(jsonPath("$.summary.complete").value(true)).andExpect(jsonPath("$.summary.profit").value(10));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->jdbc.update("UPDATE sales_order_items SET unit_cost=2,cost_total=2 WHERE id=?",id));
    }
    @Test void expenseRetriesAndVoidingPreserveHistoryWithoutDoubleCounting() throws Exception {
        String body=expense(main.getId(),"3",UUID.randomUUID().toString());createExpense(owner,body);createExpense(admin,body);
        mvc.perform(post(base+"/expenses").with(user(owner)).contentType("application/json").content(body.replace("\"amount\":3","\"amount\":4"))).andExpect(status().isConflict());
        UUID id=expenseId();for(int i=0;i<2;i++)mvc.perform(post(base+"/expenses/"+id+"/void").with(user(owner)).contentType("application/json").content("{\"reason\":\"Duplicate receipt\"}")).andExpect(status().isOk());
        mvc.perform(range("",owner,null)).andExpect(jsonPath("$.summary.expenses").value(0)).andExpect(jsonPath("$.summary.profit").value(0));
        mvc.perform(range("/expenses",owner,null)).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(range("/expenses",owner,null).param("includeVoided","true")).andExpect(jsonPath("$.content[0].status").value("VOIDED")).andExpect(jsonPath("$.content[0].voidReason").value("Duplicate receipt"));
        em.flush();
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM security_audit_events WHERE tenant_id=? AND action='EXPENSE_RECORDED'",Integer.class,tenant.getId()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM security_audit_events WHERE tenant_id=? AND action='EXPENSE_VOIDED'",Integer.class,tenant.getId()));
    }
    @Test void managersReadOnlyAssignedBranchAndMustSelectIt() throws Exception {
        for(String path:List.of("","/expenses","/missing-costs")) {
            mvc.perform(range(path,manager,main.getId())).andExpect(status().isOk());
            mvc.perform(range(path,manager,null)).andExpect(status().isBadRequest());
            mvc.perform(range(path,manager,hidden.getId())).andExpect(status().isForbidden());
            mvc.perform(range(path,manager,foreignBranch.getId())).andExpect(status().isNotFound());
        }
        mvc.perform(get(base+"/configuration").with(user(manager))).andExpect(jsonPath("$.canManage").value(false));
        for(var actor:List.of(manager,staff)) {
            mvc.perform(post(base+"/expenses").with(user(actor)).contentType("application/json").content(expense(main.getId(),"3",UUID.randomUUID().toString()))).andExpect(status().isForbidden());
            mvc.perform(post(base+"/expenses/"+UUID.randomUUID()+"/void").with(user(actor)).contentType("application/json").content("{\"reason\":\"Duplicate\"}")).andExpect(status().isForbidden());
            mvc.perform(put(base+"/costs/"+UUID.randomUUID()).with(user(actor)).contentType("application/json").content(cost("1"))).andExpect(status().isForbidden());
        }
    }
    @Test void staffAndAnonymousCannotReadProfitAndTenantsCannotReadOrModifyEachOther() throws Exception {
        for(String path:List.of("","/configuration","/expenses","/missing-costs")) {
            mvc.perform(range(path,staff,main.getId())).andExpect(status().isForbidden());
            mvc.perform(get(base+path)).andExpect(status().isUnauthorized());
        }
        createExpense(owner,expense(main.getId(),"3",UUID.randomUUID().toString()));
        mvc.perform(post(base+"/expenses/"+expenseId()+"/void").with(user(outsider)).contentType("application/json").content("{\"reason\":\"Duplicate\"}")).andExpect(status().isNotFound());
        UUID id=item(sale(main,OrderStatus.COMPLETED,"10","2020-01-10T10:00:00Z"),"1",null);
        mvc.perform(put(base+"/costs/"+id).with(user(outsider)).contentType("application/json").content(cost("1"))).andExpect(status().isNotFound());
        mvc.perform(range("",outsider,null)).andExpect(jsonPath("$.summary.sales").value(0)).andExpect(jsonPath("$.summary.expenses").value(0));
    }
    @Test void businessCalendarDatesIncludeBothEndsUsingTheBusinessTimezone() throws Exception {
        for(String instant:List.of("2019-12-31T21:00:00Z","2020-01-31T20:59:59Z","2019-12-31T20:59:59Z","2020-01-31T21:00:00Z"))
            item(sale(main,OrderStatus.COMPLETED,"10",instant),"1","4");
        mvc.perform(range("",owner,null)).andExpect(jsonPath("$.summary.sales").value(20)).andExpect(jsonPath("$.summary.costOfGoods").value(8)).andExpect(jsonPath("$.timezone").value("Africa/Dar_es_Salaam"));
        mvc.perform(get(base).with(user(owner)).param("from","2020-02-01").param("to","2020-01-31")).andExpect(status().isBadRequest());
        mvc.perform(get(base).with(user(owner)).param("from","2020-01-01").param("to","2022-01-01")).andExpect(status().isBadRequest());
    }
    @Test void expenseAndCostInputsAreValidatedAndRecordsArePaged() throws Exception {
        for(String amount:List.of("0","-1","1.001"))mvc.perform(post(base+"/expenses").with(user(owner)).contentType("application/json").content(expense(main.getId(),amount,UUID.randomUUID().toString()))).andExpect(status().isBadRequest());
        mvc.perform(post(base+"/expenses").with(user(owner)).contentType("application/json").content(expense(main.getId(),"1",UUID.randomUUID().toString()).replace("2020-01-10",LocalDate.now().plusDays(5).toString()))).andExpect(status().isBadRequest());
        mvc.perform(post(base+"/expenses").with(user(owner)).contentType("application/json").content(expense(foreignBranch.getId(),"1",UUID.randomUUID().toString()))).andExpect(status().isNotFound());
        for(int i=0;i<11;i++)createExpense(owner,expense(main.getId(),"1",UUID.randomUUID().toString()));
        mvc.perform(range("/expenses",owner,null)).andExpect(jsonPath("$.content.length()").value(10)).andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(range("/expenses",owner,null).param("page","1")).andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(range("/expenses",owner,null).param("page","-1")).andExpect(status().isBadRequest());
        UUID id=item(sale(main,OrderStatus.COMPLETED,"10","2020-01-10T10:00:00Z"),"1",null);
        for(String amount:List.of("-1","1.001"))mvc.perform(put(base+"/costs/"+id).with(user(owner)).contentType("application/json").content(cost(amount))).andExpect(status().isBadRequest());
    }
    @Test @Transactional(propagation=org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentExpenseRetriesCreateOneRecordAndConcurrentCostsKeepOneValue() throws Exception {
        String body=expense(main.getId(),"3",UUID.randomUUID().toString());
        assertEquals(List.of(200,200),parallel(()->mvc.perform(post(base+"/expenses").with(user(owner)).contentType("application/json").content(body)).andReturn().getResponse().getStatus(),()->mvc.perform(post(base+"/expenses").with(user(owner)).contentType("application/json").content(body)).andReturn().getResponse().getStatus()));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM branch_expenses WHERE tenant_id=?",Integer.class,tenant.getId()));
        UUID id=item(sale(main,OrderStatus.COMPLETED,"10","2020-01-10T10:00:00Z"),"1",null);
        assertEquals(List.of(200,409),parallel(()->costStatus(id,"1"),()->costStatus(id,"2")));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM security_audit_events WHERE tenant_id=? AND action='SALE_COST_RECORDED'",Integer.class,tenant.getId()));
    }
    int costStatus(UUID id,String value)throws Exception{return mvc.perform(put(base+"/costs/"+id).with(user(owner)).contentType("application/json").content(cost(value))).andReturn().getResponse().getStatus();}
    List<Integer> parallel(Callable<Integer> first,Callable<Integer> second)throws Exception {
        try(var pool=Executors.newFixedThreadPool(2)) {
            CountDownLatch ready=new CountDownLatch(2),start=new CountDownLatch(1);List<Future<Integer>> futures=new ArrayList<>();
            for(var task:List.of(first,second))futures.add(pool.submit(()->{ready.countDown();if(!start.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Timeout");return task.call();}));
            assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();List<Integer> result=new ArrayList<>();for(var future:futures)result.add(future.get(30,TimeUnit.SECONDS));Collections.sort(result);return result;
        }
    }
}
