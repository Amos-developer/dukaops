package com.dukaops.backend.contact;

import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.contact.dto.CustomerResponse;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly=true)
public class CustomerReadService {
    private final JdbcTemplate jdbc;
    private static final String SELECT="""
        SELECT c.*,coalesce(s.total_orders,0) AS total_orders,coalesce(s.completed_orders,0) AS completed_orders,
               coalesce(s.total_spent,0) AS total_spent,s.last_purchase_at
        FROM customers c LEFT JOIN (
            SELECT tenant_id,customer_id,count(*) AS total_orders,
                   count(*) FILTER (WHERE status='COMPLETED') AS completed_orders,
                   sum(CASE WHEN status='COMPLETED' THEN total_amount ELSE 0 END) AS total_spent,
                   max(created_at) FILTER (WHERE status='COMPLETED') AS last_purchase_at
            FROM sales_orders WHERE tenant_id=? AND customer_id IS NOT NULL GROUP BY tenant_id,customer_id
        ) s ON s.tenant_id=c.tenant_id AND s.customer_id=c.id
        """;
    public CustomerReadService(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    private void admin(TenantUserPrincipal actor) {
        if (actor==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (actor.getRole()!=UserRole.OWNER && actor.getRole()!=UserRole.ADMIN)
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Customer records and spending are restricted to owners and administrators.");
    }
    public Page<CustomerResponse> customers(TenantUserPrincipal actor,String search,ContactStatus status,int page,int size,String sort) {
        admin(actor);
        if (page<0 || page>100000 || (search!=null && search.length()>254)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid customer filters.");
        int limit=Math.min(Math.max(size,1),100);
        String ordering=switch(sort) {
            case "newest" -> "c.created_at DESC,c.id";
            case "oldest" -> "c.created_at,c.id";
            case "name" -> "lower(c.name),c.id";
            case "spending" -> "coalesce(s.total_spent,0) DESC,c.id";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown customer sort order.");
        };
        String where=" WHERE c.tenant_id=?"; List<Object> args=new ArrayList<>();args.add(actor.getTenantId());
        if (status!=null) { where+=" AND c.status=?";args.add(status.name()); }
        if (search!=null && !search.isBlank()) {
            where+=" AND (position(lower(?) in lower(c.name))>0 OR position(lower(?) in lower(coalesce(c.phone,'')))>0 OR position(lower(?) in lower(coalesce(c.email,'')))>0)";
            for(int i=0;i<3;i++)args.add(search.trim());
        }
        long count=jdbc.queryForObject("SELECT count(*) FROM customers c"+where,Long.class,args.toArray());
        args.addFirst(actor.getTenantId());args.add(limit);args.add(page*limit);
        var rows=jdbc.query(SELECT+where+" ORDER BY "+ordering+" LIMIT ? OFFSET ?",this::customer,args.toArray());
        return new PageImpl<>(rows,PageRequest.of(page,limit),count);
    }
    public CustomerResponse customer(TenantUserPrincipal actor,UUID id) {
        admin(actor);
        var rows=jdbc.query(SELECT+" WHERE c.tenant_id=? AND c.id=?",this::customer,actor.getTenantId(),actor.getTenantId(),id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Customer not found.");
        return rows.getFirst();
    }
    public CustomerSummaryService.Summary summary(TenantUserPrincipal actor) {
        admin(actor);
        long total=jdbc.queryForObject("SELECT count(*) FROM customers WHERE tenant_id=?",Long.class,actor.getTenantId());
        long active=jdbc.queryForObject("SELECT count(*) FROM customers WHERE tenant_id=? AND status='ACTIVE'",Long.class,actor.getTenantId());
        BigDecimal spent=jdbc.queryForObject("SELECT coalesce(sum(total_amount),0) FROM sales_orders WHERE tenant_id=? AND customer_id IS NOT NULL AND status='COMPLETED'",BigDecimal.class,actor.getTenantId());
        return new CustomerSummaryService.Summary(total,active,spent);
    }
    public Map<String,Object> history(TenantUserPrincipal actor,UUID id,String status,int page) {
        customer(actor,id);
        if (page<0 || page>100000 || (!status.isEmpty() && !List.of("PENDING","CONFIRMED","COMPLETED","CANCELLED").contains(status)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid purchase history filters.");
        String where=" WHERE o.tenant_id=? AND o.customer_id=?";List<Object> args=new ArrayList<>(List.of(actor.getTenantId(),id));
        if (!status.isEmpty()) { where+=" AND o.status=?";args.add(status); }
        long count=jdbc.queryForObject("SELECT count(*) FROM sales_orders o"+where,Long.class,args.toArray());args.add(page*10);
        var rows=jdbc.query("SELECT o.id,o.branch_id,b.name AS branch_name,o.customer_name,o.customer_phone,o.status,o.total_amount,o.created_at FROM sales_orders o JOIN branches b ON b.tenant_id=o.tenant_id AND b.id=o.branch_id"+where+" ORDER BY o.created_at DESC,o.id LIMIT 10 OFFSET ?",this::historyRow,args.toArray());
        return Map.of("content",rows,"totalElements",count,"totalPages",(count+9)/10,"page",page);
    }
    private CustomerResponse customer(ResultSet rs,int row) throws SQLException {
        Timestamp last=rs.getTimestamp("last_purchase_at");
        return new CustomerResponse(rs.getObject("id",UUID.class),rs.getString("name"),rs.getString("phone"),rs.getString("email"),rs.getString("address"),rs.getString("notes"),ContactStatus.valueOf(rs.getString("status")),rs.getTimestamp("created_at").toInstant(),rs.getTimestamp("updated_at").toInstant(),rs.getLong("total_orders"),rs.getLong("completed_orders"),rs.getBigDecimal("total_spent"),last==null?null:last.toInstant());
    }
    private Map<String,Object> historyRow(ResultSet rs,int row) throws SQLException {
        Map<String,Object> result=new LinkedHashMap<>();
        for(int i=1;i<=rs.getMetaData().getColumnCount();i++) {
            String key=java.util.regex.Pattern.compile("_([a-z])").matcher(rs.getMetaData().getColumnLabel(i)).replaceAll(m->m.group(1).toUpperCase(Locale.ROOT));
            Object value=rs.getObject(i);if(value instanceof Timestamp time)value=time.toInstant().toString();result.put(key,value);
        }
        return result;
    }
}
