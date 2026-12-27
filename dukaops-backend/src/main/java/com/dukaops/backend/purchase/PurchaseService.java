package com.dukaops.backend.purchase;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.audit.SecurityAuditService;
import com.dukaops.backend.branch.BranchRepository;
import com.dukaops.backend.branch.BranchStatus;
import com.dukaops.backend.inventory.InventoryService;
import com.dukaops.backend.inventory.ReceiveStockRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class PurchaseService {
    private final JdbcTemplate jdbc;
    private final BranchRepository branches;
    private final TenantUserBranchAssignmentRepository assignments;
    private final InventoryService inventory;
    private final SecurityAuditService audit;
    private static final String ORDER_SELECT = """
        SELECT p.id, p.supplier_id, s.business_name AS supplier_name, p.branch_id, b.name AS branch_name,
               p.reference, p.notes, p.due_date, p.status, p.total, p.paid, (p.total-p.paid) AS balance,
               p.created_at, p.updated_at
        FROM purchase_orders p JOIN suppliers s ON s.id=p.supplier_id AND s.tenant_id=p.tenant_id
        JOIN branches b ON b.id=p.branch_id AND b.tenant_id=p.tenant_id
        """;

    public PurchaseService(JdbcTemplate jdbc, BranchRepository branches,
            TenantUserBranchAssignmentRepository assignments, InventoryService inventory, SecurityAuditService audit) {
        this.jdbc=jdbc; this.branches=branches; this.assignments=assignments; this.inventory=inventory; this.audit=audit;
    }
    private boolean admin(TenantUserPrincipal actor) {
        return actor.getRole()==UserRole.OWNER || actor.getRole()==UserRole.ADMIN;
    }
    private void operator(TenantUserPrincipal actor) {
        if (!admin(actor) && actor.getRole()!=UserRole.MANAGER) throw error(HttpStatus.FORBIDDEN, "Purchases are unavailable for this role.");
    }
    private void requireAdmin(TenantUserPrincipal actor) {
        if (!admin(actor)) throw error(HttpStatus.FORBIDDEN, "Only owners and administrators can manage orders and payments.");
    }
    private void branchAccess(TenantUserPrincipal actor, UUID branchId) {
        operator(actor);
        if (!admin(actor) && !assignments.existsByTenant_IdAndUser_IdAndBranch_Id(actor.getTenantId(), actor.getUserId(), branchId))
            throw error(HttpStatus.FORBIDDEN, "You do not have access to this branch.");
    }

    @Transactional(readOnly=true)
    public Map<String,Object> list(TenantUserPrincipal actor, UUID branchId, String status, String search, int page) {
        operator(actor);
        if (branchId!=null) branchAccess(actor, branchId);
        if (!status.isEmpty() && !List.of("ORDERED","PARTIAL","RECEIVED","CANCELLED").contains(status))
            throw error(HttpStatus.BAD_REQUEST, "Unknown purchase status.");
        if (page<0 || page>100000 || search.length()>150) throw error(HttpStatus.BAD_REQUEST, "Invalid purchase filter.");
        String where=" WHERE p.tenant_id=?";
        List<Object> args=new ArrayList<>(); args.add(actor.getTenantId());
        if (!admin(actor)) {
            where+=" AND EXISTS (SELECT 1 FROM tenant_user_branch_assignments a WHERE a.tenant_id=p.tenant_id AND a.branch_id=p.branch_id AND a.user_id=?)";
            args.add(actor.getUserId());
        }
        if (branchId!=null) { where+=" AND p.branch_id=?"; args.add(branchId); }
        if (!status.isEmpty()) { where+=" AND p.status=?"; args.add(status); }
        if (!search.isBlank()) {
            where+=" AND (position(lower(?) in lower(s.business_name))>0 OR position(lower(?) in lower(coalesce(p.reference,'')))>0 OR position(lower(?) in lower(p.id::text))>0)";
            args.add(search.trim()); args.add(search.trim()); args.add(search.trim());
        }
        String from=" FROM purchase_orders p JOIN suppliers s ON s.id=p.supplier_id AND s.tenant_id=p.tenant_id";
        long total=jdbc.queryForObject("SELECT count(*)"+from+where, Long.class, args.toArray());
        var totals=jdbc.queryForObject("SELECT coalesce(sum(CASE WHEN p.status<>'CANCELLED' THEN p.total ELSE 0 END),0) AS ordered_value, coalesce(sum(CASE WHEN p.status<>'CANCELLED' THEN p.total-p.paid ELSE 0 END),0) AS outstanding"+from+where, this::row, args.toArray());
        args.add(10); args.add(page*10);
        var rows=jdbc.query(ORDER_SELECT+where+" ORDER BY p.created_at DESC,p.id LIMIT ? OFFSET ?", this::row, args.toArray());
        return Map.of("content",rows,"totalElements",total,"page",page,"totalPages",(total+9)/10,"summary",totals);
    }

    @Transactional(readOnly=true)
    public Map<String,Object> detail(TenantUserPrincipal actor, UUID id) {
        operator(actor);
        var rows=jdbc.query(ORDER_SELECT+" WHERE p.tenant_id=? AND p.id=?", this::row, actor.getTenantId(), id);
        if (rows.isEmpty()) throw error(HttpStatus.NOT_FOUND,"Purchase not found.");
        var order=rows.getFirst(); branchAccess(actor,(UUID)order.get("branchId"));
        order.put("items",jdbc.query("SELECT product_id,product_name,sku,quantity,received,unit_cost,line_total FROM purchase_items WHERE tenant_id=? AND purchase_id=? ORDER BY sku,product_id",this::row,actor.getTenantId(),id));
        order.put("events",jdbc.query("SELECT e.kind,e.amount,e.method,e.reference,e.created_at,u.full_name AS performed_by FROM purchase_events e JOIN tenant_users u ON u.id=e.created_by AND u.tenant_id=e.tenant_id WHERE e.tenant_id=? AND e.purchase_id=? ORDER BY e.created_at,e.id",this::row,actor.getTenantId(),id));
        return order;
    }

    public Map<String,Object> create(TenantUserPrincipal actor, PurchaseRequests.Create request) {
        requireAdmin(actor);
        // Serializes retries for this tenant; no stock is added until delivery is received.
        jdbc.queryForObject("SELECT id FROM tenants WHERE id=? FOR UPDATE", UUID.class, actor.getTenantId());
        var existing=jdbc.queryForList("SELECT id,request_payload FROM purchase_orders WHERE tenant_id=? AND request_key=?",actor.getTenantId(),request.requestKey());
        if (!existing.isEmpty()) {
            if (!existing.getFirst().get("request_payload").equals(request.toString())) throw error(HttpStatus.CONFLICT,"Retry key already used for different order details.");
            return detail(actor,(UUID)existing.getFirst().get("id"));
        }
        var branch=branches.findTenantScopedBranchById(request.branchId(),actor.getTenantId()).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Branch not found."));
        if (branch.getStatus()!=BranchStatus.ACTIVE) throw error(HttpStatus.BAD_REQUEST,"Choose an active branch.");
        if (jdbc.queryForObject("SELECT count(*) FROM suppliers WHERE tenant_id=? AND id=? AND status='ACTIVE'",Long.class,actor.getTenantId(),request.supplierId())!=1)
            throw error(HttpStatus.BAD_REQUEST,"Choose an active supplier from this business.");
        Set<UUID> seen=new HashSet<>();
        List<Map<String,Object>> products=new ArrayList<>();
        BigDecimal total=BigDecimal.ZERO;
        for (var line:request.items()) {
            if (!seen.add(line.productId())) throw error(HttpStatus.BAD_REQUEST,"A product can only appear once in an order.");
            var matches=jdbc.queryForList("SELECT name,sku FROM products WHERE tenant_id=? AND id=? AND status='ACTIVE'",actor.getTenantId(),line.productId());
            if (matches.isEmpty()) throw error(HttpStatus.BAD_REQUEST,"Choose active products from this business.");
            products.add(matches.getFirst());
            total=total.add(line.quantity().multiply(line.unitCost()).setScale(2,RoundingMode.HALF_UP));
        }
        if (total.precision()-total.scale()>16) throw error(HttpStatus.BAD_REQUEST,"Order total is too large.");
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO purchase_orders(id,tenant_id,supplier_id,branch_id,created_by,request_key,request_payload,reference,notes,due_date,total) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                id,actor.getTenantId(),request.supplierId(),request.branchId(),actor.getUserId(),request.requestKey(),request.toString(),clean(request.reference()),clean(request.notes()),request.dueDate(),total);
        for (int i=0;i<request.items().size();i++) {
            var line=request.items().get(i); var product=products.get(i);
            jdbc.update("INSERT INTO purchase_items(id,tenant_id,purchase_id,product_id,product_name,sku,quantity,unit_cost,line_total) VALUES (?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(),actor.getTenantId(),id,line.productId(),product.get("name"),product.get("sku"),line.quantity(),line.unitCost(),line.quantity().multiply(line.unitCost()).setScale(2,RoundingMode.HALF_UP));
        }
        audit.record(actor.getTenantId(),request.branchId(),"PURCHASE_CREATED",id,null,total.toPlainString(),clean(request.reference()));
        return detail(actor,id);
    }

    public Map<String,Object> receive(TenantUserPrincipal actor, UUID id, PurchaseRequests.Receive request) {
        var visible=detail(actor,id); UUID branchId=(UUID)visible.get("branchId");
        // Same lock order as InventoryService: branch first, then the purchase and stock rows.
        var branch=branches.findTenantScopedBranchByIdForUpdate(branchId,actor.getTenantId()).orElseThrow();
        var order=lock(actor,id);
        if (replay(actor,id,request.requestKey(),"RECEIPT",request.toString())) return detail(actor,id);
        if (branch.getStatus()!=BranchStatus.ACTIVE) throw error(HttpStatus.BAD_REQUEST,"Receiving is unavailable for a suspended branch.");
        if (!List.of("ORDERED","PARTIAL").contains(order.get("status"))) throw error(HttpStatus.CONFLICT,"This order cannot receive more stock.");
        Set<UUID> seen=new HashSet<>();
        for (var line:request.items()) {
            if (!seen.add(line.productId())) throw error(HttpStatus.BAD_REQUEST,"Duplicate receipt product.");
            var matches=jdbc.queryForList("SELECT quantity,received FROM purchase_items WHERE tenant_id=? AND purchase_id=? AND product_id=?",actor.getTenantId(),id,line.productId());
            if (matches.isEmpty()) throw error(HttpStatus.BAD_REQUEST,"Product is not part of this order.");
            var item=matches.getFirst();
            if (((BigDecimal)item.get("received")).add(line.quantity()).compareTo((BigDecimal)item.get("quantity"))>0)
                throw error(HttpStatus.BAD_REQUEST,"Received quantity exceeds the amount remaining on the order.");
        }
        for (var line:request.items()) {
            inventory.receiveStock(actor.getTenantId(),actor.getUserId(),actor.getRole(),new ReceiveStockRequest(branchId,line.productId(),line.quantity(),null,"PO-"+id,"Supplier purchase delivery"));
            jdbc.update("UPDATE purchase_items SET received=received+? WHERE tenant_id=? AND purchase_id=? AND product_id=?",line.quantity(),actor.getTenantId(),id,line.productId());
        }
        long remaining=jdbc.queryForObject("SELECT count(*) FROM purchase_items WHERE tenant_id=? AND purchase_id=? AND received<quantity",Long.class,actor.getTenantId(),id);
        jdbc.update("UPDATE purchase_orders SET status=?,updated_at=now() WHERE tenant_id=? AND id=?",remaining==0?"RECEIVED":"PARTIAL",actor.getTenantId(),id);
        event(actor,id,request.requestKey(),"RECEIPT",request.toString(),null,null,null);
        audit.record(actor.getTenantId(),branchId,"PURCHASE_RECEIVED",id,(String)order.get("status"),remaining==0?"RECEIVED":"PARTIAL","Delivery " + request.requestKey() + ": " + request.items().size() + " product lines");
        return detail(actor,id);
    }

    public Map<String,Object> pay(TenantUserPrincipal actor, UUID id, PurchaseRequests.Payment request) {
        requireAdmin(actor); var order=lock(actor,id);
        if (replay(actor,id,request.requestKey(),"PAYMENT",request.toString())) return detail(actor,id);
        if (order.get("status").equals("CANCELLED")) throw error(HttpStatus.CONFLICT,"Cancelled orders cannot accept payments.");
        BigDecimal paid=((BigDecimal)order.get("paid")).add(request.amount());
        if (paid.compareTo((BigDecimal)order.get("total"))>0) throw error(HttpStatus.BAD_REQUEST,"Payment exceeds the outstanding balance.");
        jdbc.update("UPDATE purchase_orders SET paid=?,updated_at=now() WHERE tenant_id=? AND id=?",paid,actor.getTenantId(),id);
        event(actor,id,request.requestKey(),"PAYMENT",request.toString(),request.amount(),request.method().name(),clean(request.reference()));
        audit.record(actor.getTenantId(),(UUID)order.get("branch_id"),"PURCHASE_PAYMENT",id,order.get("paid").toString(),paid.toPlainString(),clean(request.reference()));
        return detail(actor,id);
    }

    public Map<String,Object> cancel(TenantUserPrincipal actor, UUID id) {
        requireAdmin(actor); var order=lock(actor,id);
        if (order.get("status").equals("CANCELLED")) return detail(actor,id);
        if (!order.get("status").equals("ORDERED") || ((BigDecimal)order.get("paid")).signum()!=0)
            throw error(HttpStatus.CONFLICT,"Only unreceived, unpaid orders can be cancelled.");
        jdbc.update("UPDATE purchase_orders SET status='CANCELLED',updated_at=now() WHERE tenant_id=? AND id=?",actor.getTenantId(),id);
        audit.record(actor.getTenantId(),(UUID)order.get("branch_id"),"PURCHASE_CANCELLED",id,"ORDERED","CANCELLED",null);
        return detail(actor,id);
    }

    private Map<String,Object> lock(TenantUserPrincipal actor, UUID id) {
        operator(actor);
        var rows=jdbc.queryForList("SELECT branch_id,status,total,paid FROM purchase_orders WHERE tenant_id=? AND id=? FOR UPDATE",actor.getTenantId(),id);
        if (rows.isEmpty()) throw error(HttpStatus.NOT_FOUND,"Purchase not found.");
        branchAccess(actor,(UUID)rows.getFirst().get("branch_id")); return rows.getFirst();
    }
    private boolean replay(TenantUserPrincipal actor, UUID id, UUID key, String kind, String payload) {
        var rows=jdbc.queryForList("SELECT purchase_id,kind,payload FROM purchase_events WHERE tenant_id=? AND request_key=?",actor.getTenantId(),key);
        if (rows.isEmpty()) return false;
        var event=rows.getFirst();
        if (!id.equals(event.get("purchase_id")) || !kind.equals(event.get("kind")) || !payload.equals(event.get("payload")))
            throw error(HttpStatus.CONFLICT,"Retry key already used for a different operation.");
        return true;
    }
    private void event(TenantUserPrincipal actor, UUID id, UUID key, String kind, String payload, BigDecimal amount, String method, String reference) {
        jdbc.update("INSERT INTO purchase_events(id,tenant_id,purchase_id,request_key,kind,payload,amount,method,reference,created_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(),actor.getTenantId(),id,key,kind,payload,amount,method,reference,actor.getUserId());
    }
    private Map<String,Object> row(ResultSet rs,int index) throws SQLException {
        Map<String,Object> values=new LinkedHashMap<>();
        for (int i=1;i<=rs.getMetaData().getColumnCount();i++) {
            String label=rs.getMetaData().getColumnLabel(i);
            var matcher=java.util.regex.Pattern.compile("_([a-z])").matcher(label);
            String key=matcher.replaceAll(m->m.group(1).toUpperCase(Locale.ROOT));
            Object value=rs.getObject(i);
            if (value instanceof java.sql.Timestamp timestamp) value=timestamp.toInstant().toString();
            if (value instanceof java.sql.Date date) value=date.toLocalDate().toString();
            values.put(key,value);
        }
        return values;
    }
    private String clean(String value) { return value==null || value.isBlank()?null:value.trim(); }
    private ResponseStatusException error(HttpStatus status,String message) { return new ResponseStatusException(status,message); }
}
