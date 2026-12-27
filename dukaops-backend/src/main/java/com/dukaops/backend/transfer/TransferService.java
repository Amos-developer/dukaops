package com.dukaops.backend.transfer;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.audit.SecurityAuditService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class TransferService {
    private final JdbcTemplate jdbc;
    private final TenantUserBranchAssignmentRepository assignments;
    private final SecurityAuditService audit;
    private static final List<String> STATUSES=List.of("REQUESTED","APPROVED","IN_TRANSIT","PARTIAL","RECEIVED","CANCELLED");
    private static final String SELECT="""
        SELECT t.id,t.source_branch_id,t.destination_branch_id,t.created_by,t.reference,t.notes,t.status,
               t.created_at,t.updated_at,s.name AS source_branch_name,d.name AS destination_branch_name
        FROM stock_transfers t
        JOIN branches s ON s.tenant_id=t.tenant_id AND s.id=t.source_branch_id
        JOIN branches d ON d.tenant_id=t.tenant_id AND d.id=t.destination_branch_id
        """;
    public TransferService(JdbcTemplate jdbc,TenantUserBranchAssignmentRepository assignments,SecurityAuditService audit) {
        this.jdbc=jdbc; this.assignments=assignments; this.audit=audit;
    }
    private boolean admin(TenantUserPrincipal actor) { return actor.getRole()==UserRole.OWNER || actor.getRole()==UserRole.ADMIN; }
    private void operator(TenantUserPrincipal actor) {
        if (!admin(actor) && actor.getRole()!=UserRole.MANAGER) throw error(HttpStatus.FORBIDDEN,"Transfers are unavailable for this role.");
    }
    private boolean assigned(TenantUserPrincipal actor,UUID branchId) {
        return admin(actor) || assignments.existsByTenant_IdAndUser_IdAndBranch_Id(actor.getTenantId(),actor.getUserId(),branchId);
    }
    private void requireBranch(TenantUserPrincipal actor,UUID branchId) {
        operator(actor);
        if (!assigned(actor,branchId)) throw error(HttpStatus.FORBIDDEN,"You do not have access to this branch.");
    }
    private Map<String,Object> find(TenantUserPrincipal actor,UUID id) {
        operator(actor);
        var found=jdbc.query(SELECT+" WHERE t.tenant_id=? AND t.id=?",this::row,actor.getTenantId(),id);
        if (found.isEmpty()) throw error(HttpStatus.NOT_FOUND,"Transfer not found.");
        var transfer=found.getFirst();
        if (!assigned(actor,(UUID)transfer.get("sourceBranchId")) && !assigned(actor,(UUID)transfer.get("destinationBranchId")))
            throw error(HttpStatus.FORBIDDEN,"This transfer does not involve an assigned branch.");
        return transfer;
    }
    private void active(TenantUserPrincipal actor,UUID branchId) {
        if (jdbc.queryForObject("SELECT count(*) FROM branches WHERE tenant_id=? AND id=? AND status='ACTIVE'",Long.class,actor.getTenantId(),branchId)!=1)
            throw error(HttpStatus.BAD_REQUEST,"Choose active branches from this business.");
    }
    private Map<String,Object> lock(TenantUserPrincipal actor,UUID id) {
        var transfer=find(actor,id);
        // All inventory writers lock the branch first. Sort both branches to prevent reverse-transfer deadlocks.
        jdbc.queryForList("SELECT id FROM branches WHERE tenant_id=? AND id IN (?,?) ORDER BY id FOR UPDATE",
                actor.getTenantId(),transfer.get("sourceBranchId"),transfer.get("destinationBranchId"));
        jdbc.queryForObject("SELECT id FROM stock_transfers WHERE tenant_id=? AND id=? FOR UPDATE",UUID.class,actor.getTenantId(),id);
        return find(actor,id);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> options(TenantUserPrincipal actor,UUID sourceBranchId) {
        operator(actor);
        var sources=jdbc.query("SELECT id,name FROM branches b WHERE tenant_id=? AND status='ACTIVE'"+
                (admin(actor)?"":" AND EXISTS (SELECT 1 FROM tenant_user_branch_assignments a WHERE a.tenant_id=b.tenant_id AND a.branch_id=b.id AND a.user_id=?)")+" ORDER BY name,id",
                this::row,admin(actor)?new Object[]{actor.getTenantId()}:new Object[]{actor.getTenantId(),actor.getUserId()});
        // Destination selection intentionally exposes only tenant branch IDs/names, never their inventory or costs.
        var destinations=jdbc.query("SELECT id,name FROM branches WHERE tenant_id=? AND status='ACTIVE' ORDER BY name,id",this::row,actor.getTenantId());
        List<Map<String,Object>> products=List.of();
        if (sourceBranchId!=null) {
            requireBranch(actor,sourceBranchId); active(actor,sourceBranchId);
            products=jdbc.query("SELECT p.id AS product_id,p.name AS product_name,p.sku,s.quantity AS available FROM stock_levels s JOIN products p ON p.tenant_id=s.tenant_id AND p.id=s.product_id WHERE s.tenant_id=? AND s.branch_id=? AND s.quantity>0 AND p.status='ACTIVE' ORDER BY p.name,p.id",this::row,actor.getTenantId(),sourceBranchId);
        }
        return Map.of("sourceBranches",sources,"destinationBranches",destinations,"products",products);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> list(TenantUserPrincipal actor,UUID branchId,String status,String search,int page) {
        operator(actor);
        if (branchId!=null) requireBranch(actor,branchId);
        if ((!status.isEmpty() && !STATUSES.contains(status)) || search.length()>150 || page<0 || page>100000)
            throw error(HttpStatus.BAD_REQUEST,"Invalid transfer filters.");
        String where=" WHERE t.tenant_id=?";
        List<Object> args=new ArrayList<>(); args.add(actor.getTenantId());
        if (!admin(actor)) {
            where+=" AND EXISTS (SELECT 1 FROM tenant_user_branch_assignments a WHERE a.tenant_id=t.tenant_id AND a.user_id=? AND a.branch_id IN (t.source_branch_id,t.destination_branch_id))";
            args.add(actor.getUserId());
        }
        if (branchId!=null) { where+=" AND (t.source_branch_id=? OR t.destination_branch_id=?)"; args.add(branchId);args.add(branchId); }
        if (!status.isEmpty()) { where+=" AND t.status=?";args.add(status); }
        if (!search.isBlank()) {
            where+=" AND (position(lower(?) in lower(concat(s.name,' ',d.name,' ',coalesce(t.reference,''),' ',t.id::text)))>0)";args.add(search.trim());
        }
        String from=" FROM stock_transfers t JOIN branches s ON s.tenant_id=t.tenant_id AND s.id=t.source_branch_id JOIN branches d ON d.tenant_id=t.tenant_id AND d.id=t.destination_branch_id";
        long total=jdbc.queryForObject("SELECT count(*)"+from+where,Long.class,args.toArray());
        var summary=jdbc.queryForObject("SELECT count(*) FILTER (WHERE t.status='REQUESTED') AS awaiting_approval,count(*) FILTER (WHERE t.status IN ('IN_TRANSIT','PARTIAL')) AS in_transit,count(*) FILTER (WHERE t.status='RECEIVED') AS completed"+from+where,this::row,args.toArray());
        args.add(10);args.add(page*10);
        var rows=jdbc.query(SELECT+where+" ORDER BY t.created_at DESC,t.id LIMIT ? OFFSET ?",this::row,args.toArray());
        return Map.of("content",rows,"totalElements",total,"totalPages",(total+9)/10,"page",page,"summary",summary);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> detail(TenantUserPrincipal actor,UUID id) {
        var transfer=find(actor,id);
        transfer.put("items",items(actor,id));
        transfer.put("events",jdbc.query("SELECT e.kind,e.notes,e.line_count,e.created_at,u.full_name AS performed_by FROM stock_transfer_events e JOIN tenant_users u ON u.tenant_id=e.tenant_id AND u.id=e.created_by WHERE e.tenant_id=? AND e.transfer_id=? ORDER BY e.created_at,e.id",this::row,actor.getTenantId(),id));
        String status=(String)transfer.get("status");
        boolean source=assigned(actor,(UUID)transfer.get("sourceBranchId")),destination=assigned(actor,(UUID)transfer.get("destinationBranchId"));
        transfer.put("permissions",Map.of("canApprove",admin(actor)&&status.equals("REQUESTED"),
                "canDispatch",source&&status.equals("APPROVED"),
                "canReceive",destination&&List.of("IN_TRANSIT","PARTIAL").contains(status),
                "canCancel",(admin(actor)&&List.of("REQUESTED","APPROVED").contains(status)) || (source&&actor.getUserId().equals(transfer.get("createdBy"))&&status.equals("REQUESTED"))));
        return transfer;
    }
    private List<Map<String,Object>> items(TenantUserPrincipal actor,UUID id) {
        return jdbc.query("SELECT product_id,product_name,sku,quantity,received FROM stock_transfer_items WHERE tenant_id=? AND transfer_id=? ORDER BY product_id",this::row,actor.getTenantId(),id);
    }
    public Map<String,Object> create(TenantUserPrincipal actor,TransferRequests.Create request) {
        operator(actor); requireBranch(actor,request.sourceBranchId());
        jdbc.queryForObject("SELECT id FROM tenants WHERE id=? FOR UPDATE",UUID.class,actor.getTenantId());
        var existing=jdbc.queryForList("SELECT id,request_payload FROM stock_transfers WHERE tenant_id=? AND request_key=?",actor.getTenantId(),request.requestKey());
        if (!existing.isEmpty()) {
            if (!existing.getFirst().get("request_payload").equals(request.toString())) throw error(HttpStatus.CONFLICT,"Retry key already used for different transfer details.");
            return detail(actor,(UUID)existing.getFirst().get("id"));
        }
        if (request.sourceBranchId().equals(request.destinationBranchId())) throw error(HttpStatus.BAD_REQUEST,"Source and destination must be different branches.");
        active(actor,request.sourceBranchId());active(actor,request.destinationBranchId());
        Set<UUID> seen=new HashSet<>(); List<Map<String,Object>> products=new ArrayList<>();
        for (var item:request.items()) {
            if (!seen.add(item.productId())) throw error(HttpStatus.BAD_REQUEST,"A product can only appear once in a transfer.");
            var product=jdbc.queryForList("SELECT p.name,p.sku,s.quantity FROM products p JOIN stock_levels s ON s.tenant_id=p.tenant_id AND s.product_id=p.id WHERE p.tenant_id=? AND p.id=? AND p.status='ACTIVE' AND s.branch_id=?",actor.getTenantId(),item.productId(),request.sourceBranchId());
            if (product.isEmpty() || ((BigDecimal)product.getFirst().get("quantity")).compareTo(item.quantity())<0)
                throw error(HttpStatus.BAD_REQUEST,"Requested products must be active and available at the source branch.");
            products.add(product.getFirst());
        }
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO stock_transfers(id,tenant_id,source_branch_id,destination_branch_id,created_by,request_key,request_payload,reference,notes) VALUES (?,?,?,?,?,?,?,?,?)",
                id,actor.getTenantId(),request.sourceBranchId(),request.destinationBranchId(),actor.getUserId(),request.requestKey(),request.toString(),clean(request.reference()),clean(request.notes()));
        for (int i=0;i<request.items().size();i++) {
            var item=request.items().get(i);var product=products.get(i);
            jdbc.update("INSERT INTO stock_transfer_items(id,tenant_id,transfer_id,product_id,product_name,sku,quantity) VALUES (?,?,?,?,?,?,?)",UUID.randomUUID(),actor.getTenantId(),id,item.productId(),product.get("name"),product.get("sku"),item.quantity());
        }
        event(actor,id,request.requestKey(),"REQUESTED",request.toString(),clean(request.notes()),request.items().size());
        audit.record(actor.getTenantId(),request.sourceBranchId(),"TRANSFER_REQUESTED",id,null,"REQUESTED",clean(request.reference()));
        return detail(actor,id);
    }
    public Map<String,Object> approve(TenantUserPrincipal actor,UUID id,TransferRequests.Action request) {
        if (!admin(actor)) throw error(HttpStatus.FORBIDDEN,"Only owners and administrators can approve transfers.");
        var transfer=lock(actor,id);
        if (replay(actor,id,request.requestKey(),"APPROVED",request.toString())) return detail(actor,id);
        expect(transfer,"REQUESTED");active(actor,(UUID)transfer.get("sourceBranchId"));active(actor,(UUID)transfer.get("destinationBranchId"));
        change(actor,id,transfer,"APPROVED",request.requestKey(),"APPROVED",request.toString(),null,0);
        return detail(actor,id);
    }
    public Map<String,Object> dispatch(TenantUserPrincipal actor,UUID id,TransferRequests.Action request) {
        var transfer=lock(actor,id);UUID source=(UUID)transfer.get("sourceBranchId"); requireBranch(actor,source);
        if (replay(actor,id,request.requestKey(),"DISPATCHED",request.toString())) return detail(actor,id);
        expect(transfer,"APPROVED");active(actor,source);active(actor,(UUID)transfer.get("destinationBranchId"));
        var lines=items(actor,id);
        for (var line:lines) {
            if (jdbc.queryForObject("SELECT count(*) FROM products WHERE tenant_id=? AND id=? AND status='ACTIVE'",Long.class,actor.getTenantId(),line.get("productId"))!=1)
                throw error(HttpStatus.BAD_REQUEST,"Inactive products cannot be dispatched.");
            move(actor,id,source,(UUID)line.get("productId"),((BigDecimal)line.get("quantity")).negate(),"TRANSFER_OUT");
        }
        change(actor,id,transfer,"IN_TRANSIT",request.requestKey(),"DISPATCHED",request.toString(),null,lines.size());
        return detail(actor,id);
    }
    public Map<String,Object> receive(TenantUserPrincipal actor,UUID id,TransferRequests.Receive request) {
        var transfer=lock(actor,id);UUID destination=(UUID)transfer.get("destinationBranchId"); requireBranch(actor,destination);
        if (replay(actor,id,request.requestKey(),"RECEIVED",request.toString())) return detail(actor,id);
        if (!List.of("IN_TRANSIT","PARTIAL").contains(transfer.get("status"))) throw error(HttpStatus.CONFLICT,"Only dispatched transfers can receive stock.");
        active(actor,destination);
        Set<UUID> seen=new HashSet<>();
        for (var item:request.items()) {
            if (!seen.add(item.productId())) throw error(HttpStatus.BAD_REQUEST,"Duplicate received product.");
            var found=jdbc.queryForList("SELECT quantity,received FROM stock_transfer_items WHERE tenant_id=? AND transfer_id=? AND product_id=?",actor.getTenantId(),id,item.productId());
            if (found.isEmpty() || ((BigDecimal)found.getFirst().get("received")).add(item.quantity()).compareTo((BigDecimal)found.getFirst().get("quantity"))>0)
                throw error(HttpStatus.BAD_REQUEST,"Received quantities must not exceed the outstanding dispatched quantities.");
        }
        for (var item:request.items()) {
            move(actor,id,destination,item.productId(),item.quantity(),"TRANSFER_IN");
            jdbc.update("UPDATE stock_transfer_items SET received=received+? WHERE tenant_id=? AND transfer_id=? AND product_id=?",item.quantity(),actor.getTenantId(),id,item.productId());
        }
        long remaining=jdbc.queryForObject("SELECT count(*) FROM stock_transfer_items WHERE tenant_id=? AND transfer_id=? AND received<quantity",Long.class,actor.getTenantId(),id);
        change(actor,id,transfer,remaining==0?"RECEIVED":"PARTIAL",request.requestKey(),"RECEIVED",request.toString(),clean(request.notes()),request.items().size());
        return detail(actor,id);
    }
    public Map<String,Object> cancel(TenantUserPrincipal actor,UUID id,TransferRequests.Action request) {
        var transfer=lock(actor,id);
        if (!admin(actor) && !(assigned(actor,(UUID)transfer.get("sourceBranchId")) && actor.getUserId().equals(transfer.get("createdBy"))))
            throw error(HttpStatus.FORBIDDEN,"Only owners, administrators or the requesting source manager can cancel this request.");
        if (replay(actor,id,request.requestKey(),"CANCELLED",request.toString())) return detail(actor,id);
        if (!(admin(actor)?List.of("REQUESTED","APPROVED").contains(transfer.get("status")):transfer.get("status").equals("REQUESTED")))
            throw error(HttpStatus.CONFLICT,"This transfer can no longer be cancelled.");
        change(actor,id,transfer,"CANCELLED",request.requestKey(),"CANCELLED",request.toString(),null,0);
        return detail(actor,id);
    }
    private void move(TenantUserPrincipal actor,UUID id,UUID branch,UUID product,BigDecimal delta,String type) {
        if (delta.signum()>0) jdbc.update("INSERT INTO stock_levels(id,tenant_id,branch_id,product_id,quantity,reorder_level) VALUES (?,?,?,?,0,0) ON CONFLICT (tenant_id,branch_id,product_id) DO NOTHING",UUID.randomUUID(),actor.getTenantId(),branch,product);
        var updated=jdbc.queryForList("UPDATE stock_levels SET quantity=quantity+?,updated_at=now() WHERE tenant_id=? AND branch_id=? AND product_id=? AND quantity+? BETWEEN 0 AND 99999999999.999 RETURNING quantity",delta,actor.getTenantId(),branch,product,delta);
        if (updated.isEmpty()) throw error(HttpStatus.BAD_REQUEST,"Insufficient source stock or destination stock limit exceeded. Refresh stock and try again.");
        jdbc.update("INSERT INTO stock_movements(id,tenant_id,branch_id,product_id,movement_type,quantity_change,quantity_after,reference,notes,performed_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID(),actor.getTenantId(),branch,product,type,delta,updated.getFirst().get("quantity"),"TR-"+id,type.equals("TRANSFER_OUT")?"Transfer dispatched":"Transfer delivery received",actor.getUserId());
    }
    private void expect(Map<String,Object> transfer,String status) {
        if (!status.equals(transfer.get("status"))) throw error(HttpStatus.CONFLICT,"The transfer status has changed. Refresh before trying again.");
    }
    private void change(TenantUserPrincipal actor,UUID id,Map<String,Object> before,String status,UUID key,String kind,String payload,String notes,int lines) {
        jdbc.update("UPDATE stock_transfers SET status=?,updated_at=now() WHERE tenant_id=? AND id=?",status,actor.getTenantId(),id);
        event(actor,id,key,kind,payload,notes,lines);
        audit.record(actor.getTenantId(),(UUID)before.get(kind.equals("RECEIVED")?"destinationBranchId":"sourceBranchId"),"TRANSFER_"+kind,id,(String)before.get("status"),status,notes);
    }
    private void event(TenantUserPrincipal actor,UUID id,UUID key,String kind,String payload,String notes,int lines) {
        jdbc.update("INSERT INTO stock_transfer_events(id,tenant_id,transfer_id,request_key,kind,payload,notes,line_count,created_by) VALUES (?,?,?,?,?,?,?,?,?)",UUID.randomUUID(),actor.getTenantId(),id,key,kind,payload,notes,lines,actor.getUserId());
    }
    private boolean replay(TenantUserPrincipal actor,UUID id,UUID key,String kind,String payload) {
        var events=jdbc.queryForList("SELECT transfer_id,kind,payload FROM stock_transfer_events WHERE tenant_id=? AND request_key=?",actor.getTenantId(),key);
        if (events.isEmpty()) return false;
        var event=events.getFirst();
        if (!id.equals(event.get("transfer_id")) || !kind.equals(event.get("kind")) || !payload.equals(event.get("payload")))
            throw error(HttpStatus.CONFLICT,"Retry key already used for a different transfer operation.");
        return true;
    }
    private Map<String,Object> row(ResultSet rs,int index) throws SQLException {
        Map<String,Object> result=new LinkedHashMap<>();
        for (int i=1;i<=rs.getMetaData().getColumnCount();i++) {
            String label=rs.getMetaData().getColumnLabel(i);
            String key=java.util.regex.Pattern.compile("_([a-z])").matcher(label).replaceAll(m->m.group(1).toUpperCase(Locale.ROOT));
            Object value=rs.getObject(i);
            if (value instanceof java.sql.Timestamp timestamp) value=timestamp.toInstant().toString();
            result.put(key,value);
        }
        return result;
    }
    private String clean(String text) { return text==null || text.isBlank()?null:text.trim(); }
    private ResponseStatusException error(HttpStatus status,String message) { return new ResponseStatusException(status,message); }
}
