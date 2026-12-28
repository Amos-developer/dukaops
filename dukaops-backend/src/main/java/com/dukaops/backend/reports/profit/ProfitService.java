package com.dukaops.backend.reports.profit;

import java.math.*;
import java.sql.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.audit.SecurityAuditService;
import com.dukaops.backend.tenant.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class ProfitService {
    private final JdbcTemplate jdbc;
    private final AccessPolicy access;
    private final TenantRepository tenants;
    private final SecurityAuditService audit;
    public ProfitService(JdbcTemplate jdbc,AccessPolicy access,TenantRepository tenants,SecurityAuditService audit) {
        this.jdbc=jdbc;this.access=access;this.tenants=tenants;this.audit=audit;
    }
    private void reader(TenantUserPrincipal actor) {
        if (actor==null) throw error(HttpStatus.UNAUTHORIZED,"Sign in to view reports.");
        if (!List.of(UserRole.OWNER,UserRole.ADMIN,UserRole.MANAGER).contains(actor.getRole()))
            throw error(HttpStatus.FORBIDDEN,"Profit reports are unavailable for this role.");
    }
    private void admin(TenantUserPrincipal actor) {
        reader(actor);
        if (!access.businessAdmin(actor)) throw error(HttpStatus.FORBIDDEN,"Only owners and administrators can manage expenses or record historical costs.");
    }
    private Tenant tenant(TenantUserPrincipal actor) {
        return tenants.findById(actor.getTenantId()).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Business not found."));
    }
    private ZoneId zone(Tenant tenant) { return ZoneId.of(tenant.getTimezone()==null?"Africa/Dar_es_Salaam":tenant.getTimezone()); }
    private record Scope(UUID tenantId,UUID branchId,LocalDate from,LocalDate to,Instant start,Instant end,String currency,String timezone) {}
    private Scope scope(TenantUserPrincipal actor,UUID branchId,LocalDate from,LocalDate to) {
        reader(actor);
        if (actor.getRole()==UserRole.MANAGER && branchId==null) throw error(HttpStatus.BAD_REQUEST,"Select an assigned branch for the profit report.");
        if (branchId!=null) access.requireBranch(actor,branchId);
        if (from==null || to==null || from.getYear()<1900 || to.getYear()>9999 || to.isBefore(from) || ChronoUnit.DAYS.between(from,to)>365)
            throw error(HttpStatus.BAD_REQUEST,"Choose a valid date range of up to 366 days.");
        var business=tenant(actor);var timezone=zone(business);
        return new Scope(actor.getTenantId(),branchId,from,to,from.atStartOfDay(timezone).toInstant(),to.plusDays(1).atStartOfDay(timezone).toInstant(),business.getCurrency(),timezone.getId());
    }
    @Transactional(readOnly=true)
    public Map<String,Object> configuration(TenantUserPrincipal actor) {
        reader(actor);var business=tenant(actor);var timezone=zone(business);var today=LocalDate.now(timezone);
        return Map.of("currency",business.getCurrency(),"timezone",timezone.getId(),"from",today.minusDays(29).toString(),"to",today.toString(),"canManage",access.businessAdmin(actor));
    }
    private String orderFilter(Scope scope,List<Object> args) {
        args.add(scope.tenantId());args.add(Timestamp.from(scope.start()));args.add(Timestamp.from(scope.end()));
        String filter="o.tenant_id=? AND o.status='COMPLETED' AND o.created_at>=? AND o.created_at<?";
        if(scope.branchId()!=null){filter+=" AND o.branch_id=?";args.add(scope.branchId());}return filter;
    }
    private String expenseFilter(Scope scope,List<Object> args) {
        args.add(scope.tenantId());args.add(scope.from());args.add(scope.to());
        String filter="e.tenant_id=? AND e.incurred_on>=? AND e.incurred_on<=?";
        if(scope.branchId()!=null){filter+=" AND e.branch_id=?";args.add(scope.branchId());}return filter;
    }
    @Transactional(readOnly=true)
    public Map<String,Object> report(TenantUserPrincipal actor,UUID branchId,LocalDate from,LocalDate to) {
        var scope=scope(actor,branchId,from,to);List<Object> args=new ArrayList<>();
        String orderFilter=orderFilter(scope,args),expenseFilter=expenseFilter(scope,args);
        args.add(scope.tenantId());String branchFilter="b.tenant_id=?";
        if(branchId!=null){branchFilter+=" AND b.id=?";args.add(branchId);}
        String sql="""
            WITH order_costs AS (
                SELECT o.id,o.branch_id,o.total_amount,count(i.id) AS item_count,
                       coalesce(sum(i.cost_total),0) AS known_cost,
                       count(i.id) FILTER (WHERE i.unit_cost IS NULL OR i.cost_total IS NULL) AS missing_lines
                FROM sales_orders o LEFT JOIN sales_order_items i ON i.tenant_id=o.tenant_id AND i.order_id=o.id
                WHERE %s GROUP BY o.id,o.branch_id,o.total_amount
            ), sales AS (
                SELECT branch_id,sum(total_amount) AS sales,count(*) AS completed_sales,
                       sum(known_cost) AS known_cost_of_goods,sum(missing_lines) AS missing_cost_lines,
                       count(*) FILTER (WHERE item_count=0) AS orders_without_items,
                       count(*) FILTER (WHERE item_count=0 OR missing_lines>0) AS uncosted_sales
                FROM order_costs GROUP BY branch_id
            ), expenses AS (
                SELECT e.branch_id,sum(e.amount) AS expenses FROM branch_expenses e WHERE %s AND e.status='RECORDED' GROUP BY e.branch_id
            )
            SELECT b.id AS branch_id,b.name AS branch_name,coalesce(s.sales,0) AS sales,
                   coalesce(s.completed_sales,0) AS completed_sales,coalesce(s.known_cost_of_goods,0) AS known_cost_of_goods,
                   coalesce(s.missing_cost_lines,0) AS missing_cost_lines,coalesce(s.orders_without_items,0) AS orders_without_items,
                   coalesce(s.uncosted_sales,0) AS uncosted_sales,coalesce(e.expenses,0) AS expenses
            FROM branches b LEFT JOIN sales s ON s.branch_id=b.id LEFT JOIN expenses e ON e.branch_id=b.id
            WHERE %s ORDER BY lower(b.name),b.id
            """.formatted(orderFilter,expenseFilter,branchFilter);
        var branches=jdbc.query(sql,this::row,args.toArray());
        Map<String,Object> total=new LinkedHashMap<>();
        for(String amount:List.of("sales","knownCostOfGoods","expenses"))total.put(amount,BigDecimal.ZERO);
        for(String count:List.of("completedSales","missingCostLines","ordersWithoutItems","uncostedSales"))total.put(count,0L);
        for(var branch:branches) {
            for(String amount:List.of("sales","knownCostOfGoods","expenses"))total.put(amount,decimal(total,amount).add(decimal(branch,amount)));
            for(String count:List.of("completedSales","missingCostLines","ordersWithoutItems","uncostedSales"))total.put(count,number(total,count)+number(branch,count));
            calculate(branch);
        }
        calculate(total);
        return Map.of("summary",total,"branches",branches,"currency",scope.currency(),"timezone",scope.timezone(),"from",from.toString(),"to",to.toString());
    }
    private BigDecimal decimal(Map<String,Object> values,String key) { return (BigDecimal)values.get(key); }
    private long number(Map<String,Object> values,String key) { return ((Number)values.get(key)).longValue(); }
    private void calculate(Map<String,Object> values) {
        boolean complete=number(values,"uncostedSales")==0;values.put("complete",complete);
        BigDecimal cost=complete?decimal(values,"knownCostOfGoods"):null;
        BigDecimal gross=complete?decimal(values,"sales").subtract(cost):null;
        BigDecimal profit=complete?gross.subtract(decimal(values,"expenses")):null;
        values.put("costOfGoods",cost);values.put("grossProfit",gross);values.put("profit",profit);
        values.put("profitMargin",complete && decimal(values,"sales").signum()>0?profit.multiply(new BigDecimal("100")).divide(decimal(values,"sales"),2,RoundingMode.HALF_UP):null);
    }
    private void page(int page){if(page<0 || page>100000)throw error(HttpStatus.BAD_REQUEST,"Invalid page.");}
    @Transactional(readOnly=true)
    public Map<String,Object> expenses(TenantUserPrincipal actor,UUID branchId,LocalDate from,LocalDate to,int page,boolean includeVoided) {
        var scope=scope(actor,branchId,from,to);page(page);List<Object> args=new ArrayList<>();String filter=expenseFilter(scope,args);
        if(!includeVoided)filter+=" AND e.status='RECORDED'";
        long count=jdbc.queryForObject("SELECT count(*) FROM branch_expenses e WHERE "+filter,Long.class,args.toArray());args.add(page*10);
        var rows=jdbc.query("SELECT e.id,e.branch_id,b.name AS branch_name,e.incurred_on,e.category,e.description,e.reference,e.amount,e.status,e.created_at,u.full_name AS recorded_by,e.void_reason,e.voided_at FROM branch_expenses e JOIN branches b ON b.tenant_id=e.tenant_id AND b.id=e.branch_id JOIN tenant_users u ON u.tenant_id=e.tenant_id AND u.id=e.created_by WHERE "+filter+" ORDER BY e.incurred_on DESC,e.created_at DESC,e.id LIMIT 10 OFFSET ?",this::row,args.toArray());
        return Map.of("content",rows,"totalElements",count,"totalPages",(count+9)/10,"page",page);
    }
    public Map<String,Object> createExpense(TenantUserPrincipal actor,ProfitRequests.Expense request) {
        admin(actor);
        var previous=jdbc.queryForList("SELECT id,request_payload FROM branch_expenses WHERE tenant_id=? AND request_key=?",actor.getTenantId(),request.requestKey());
        if(!previous.isEmpty())return expenseReplay(actor,previous.getFirst(),request);
        access.requireBranch(actor,request.branchId());
        if(jdbc.queryForObject("SELECT count(*) FROM branches WHERE tenant_id=? AND id=? AND status='ACTIVE'",Long.class,actor.getTenantId(),request.branchId())!=1)
            throw error(HttpStatus.BAD_REQUEST,"Record new expenses against an active branch.");
        if(request.incurredOn().getYear()<1900 || request.incurredOn().isAfter(LocalDate.now(zone(tenant(actor)))))throw error(HttpStatus.BAD_REQUEST,"Choose an expense date from 1900 through today.");
        UUID id=UUID.randomUUID();
        int inserted=jdbc.update("INSERT INTO branch_expenses(id,tenant_id,branch_id,request_key,request_payload,incurred_on,category,description,reference,amount,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT (tenant_id,request_key) DO NOTHING",id,actor.getTenantId(),request.branchId(),request.requestKey(),request.toString(),request.incurredOn(),request.category().name(),request.description().trim(),clean(request.reference()),request.amount(),actor.getUserId());
        if(inserted==0){var existing=jdbc.queryForMap("SELECT id,request_payload FROM branch_expenses WHERE tenant_id=? AND request_key=?",actor.getTenantId(),request.requestKey());return expenseReplay(actor,existing,request);}
        audit.record(actor.getTenantId(),request.branchId(),"EXPENSE_RECORDED",id,null,request.amount().toPlainString(),request.description().trim());
        return expense(actor,id);
    }
    private Map<String,Object> expenseReplay(TenantUserPrincipal actor,Map<String,Object> existing,ProfitRequests.Expense request) {
        if(!existing.get("request_payload").equals(request.toString()))throw error(HttpStatus.CONFLICT,"This retry key was already used for different expense details.");
        return expense(actor,(UUID)existing.get("id"));
    }
    private Map<String,Object> expense(TenantUserPrincipal actor,UUID id) {
        return jdbc.queryForObject("SELECT id,branch_id,incurred_on,category,description,reference,amount,status,void_reason,voided_at FROM branch_expenses WHERE tenant_id=? AND id=?",this::row,actor.getTenantId(),id);
    }
    public Map<String,Object> voidExpense(TenantUserPrincipal actor,UUID id,ProfitRequests.VoidExpense request) {
        admin(actor);String reason=request.reason().trim();if(reason.length()<3)throw error(HttpStatus.BAD_REQUEST,"Explain why this expense is being voided.");
        var rows=jdbc.queryForList("SELECT branch_id,status,void_reason FROM branch_expenses WHERE tenant_id=? AND id=? FOR UPDATE",actor.getTenantId(),id);
        if(rows.isEmpty())throw error(HttpStatus.NOT_FOUND,"Expense not found.");var current=rows.getFirst();
        if(current.get("status").equals("VOIDED")) {
            if(!reason.equals(current.get("void_reason")))throw error(HttpStatus.CONFLICT,"This expense has already been voided.");
            return expense(actor,id);
        }
        jdbc.update("UPDATE branch_expenses SET status='VOIDED',voided_by=?,voided_at=now(),void_reason=? WHERE tenant_id=? AND id=?",actor.getUserId(),reason,actor.getTenantId(),id);
        audit.record(actor.getTenantId(),(UUID)current.get("branch_id"),"EXPENSE_VOIDED",id,"RECORDED","VOIDED",reason);
        return expense(actor,id);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> missingCosts(TenantUserPrincipal actor,UUID branchId,LocalDate from,LocalDate to,int page) {
        var scope=scope(actor,branchId,from,to);page(page);List<Object> args=new ArrayList<>();
        String filter=orderFilter(scope,args)+" AND (i.id IS NULL OR i.unit_cost IS NULL OR i.cost_total IS NULL)";
        String join=" FROM sales_orders o LEFT JOIN sales_order_items i ON i.tenant_id=o.tenant_id AND i.order_id=o.id";
        long count=jdbc.queryForObject("SELECT count(*)"+join+" WHERE "+filter,Long.class,args.toArray());args.add(page*10);
        var rows=jdbc.query("SELECT i.id AS item_id,o.id AS order_id,o.branch_id,b.name AS branch_name,o.created_at,p.name AS product_name,p.sku,i.quantity"+join+" JOIN branches b ON b.tenant_id=o.tenant_id AND b.id=o.branch_id LEFT JOIN products p ON p.tenant_id=i.tenant_id AND p.id=i.product_id WHERE "+filter+" ORDER BY o.created_at DESC,o.id,i.id LIMIT 10 OFFSET ?",this::row,args.toArray());
        return Map.of("content",rows,"totalElements",count,"totalPages",(count+9)/10,"page",page);
    }
    public Map<String,Object> recordCost(TenantUserPrincipal actor,UUID id,ProfitRequests.HistoricalCost request) {
        admin(actor);String reason=request.reason().trim();if(reason.length()<5)throw error(HttpStatus.BAD_REQUEST,"Provide the source of the verified historical cost.");
        var rows=jdbc.queryForList("SELECT i.quantity,i.unit_cost,i.cost_total,o.branch_id,o.status FROM sales_order_items i JOIN sales_orders o ON o.tenant_id=i.tenant_id AND o.id=i.order_id WHERE i.tenant_id=? AND i.id=? FOR UPDATE OF i",actor.getTenantId(),id);
        if(rows.isEmpty())throw error(HttpStatus.NOT_FOUND,"Sale item not found.");var item=rows.getFirst();
        if(!item.get("status").equals("COMPLETED"))throw error(HttpStatus.BAD_REQUEST,"Historical costs can be recorded only for completed sales.");
        if(item.get("unit_cost")!=null) {
            if(((BigDecimal)item.get("unit_cost")).compareTo(request.unitCost())!=0)throw error(HttpStatus.CONFLICT,"This sale already has a recorded cost, which cannot be changed.");
            return Map.of("itemId",id,"unitCost",item.get("unit_cost"),"costTotal",item.get("cost_total"));
        }
        BigDecimal total=((BigDecimal)item.get("quantity")).multiply(request.unitCost()).setScale(2,RoundingMode.HALF_UP);
        jdbc.update("UPDATE sales_order_items SET unit_cost=?,cost_total=? WHERE tenant_id=? AND id=?",request.unitCost(),total,actor.getTenantId(),id);
        audit.record(actor.getTenantId(),(UUID)item.get("branch_id"),"SALE_COST_RECORDED",id,null,total.toPlainString(),reason);
        return Map.of("itemId",id,"unitCost",request.unitCost(),"costTotal",total);
    }
    private Map<String,Object> row(ResultSet rs,int index) throws SQLException {
        Map<String,Object> values=new LinkedHashMap<>();
        for(int i=1;i<=rs.getMetaData().getColumnCount();i++) {
            String key=java.util.regex.Pattern.compile("_([a-z])").matcher(rs.getMetaData().getColumnLabel(i)).replaceAll(m->m.group(1).toUpperCase(Locale.ROOT));
            Object value=rs.getObject(i);if(value instanceof Timestamp timestamp)value=timestamp.toInstant().toString();if(value instanceof java.sql.Date date)value=date.toLocalDate().toString();values.put(key,value);
        }
        return values;
    }
    private String clean(String value){return value==null || value.isBlank()?null:value.trim();}
    private ResponseStatusException error(HttpStatus status,String message){return new ResponseStatusException(status,message);}
}
