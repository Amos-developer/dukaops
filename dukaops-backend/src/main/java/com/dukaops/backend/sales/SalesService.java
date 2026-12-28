package com.dukaops.backend.sales;

import java.math.*;
import java.util.*;
import com.dukaops.backend.auth.*;
import com.dukaops.backend.audit.SecurityAuditService;
import com.dukaops.backend.branch.*;
import com.dukaops.backend.branch.inventory.*;
import com.dukaops.backend.branch.inventory.repository.*;
import com.dukaops.backend.contact.*;
import com.dukaops.backend.sales.dto.*;
import com.dukaops.backend.product.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SalesService {
    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;
    private final SalesOrderRepository orders;
    private final SalesOrderItemRepository items;
    private final SalesPaymentRepository payments;
    private final BranchRepository branches;
    private final ProductRepository products;
    private final StockLevelRepository stock;
    private final StockMovementRepository movements;
    private final TenantUserRepository users;
    private final TenantUserBranchAssignmentRepository assignments;
    private final CustomerRepository customers;
    private final SecurityAuditService audit;
    private final JdbcTemplate jdbc;

    public SalesService(SalesOrderRepository orders,SalesOrderItemRepository items,SalesPaymentRepository payments,
            BranchRepository branches,ProductRepository products,StockLevelRepository stock,StockMovementRepository movements,
            TenantUserRepository users,TenantUserBranchAssignmentRepository assignments,CustomerRepository customers,
            SecurityAuditService audit,JdbcTemplate jdbc) {
        this.orders=orders;this.items=items;this.payments=payments;this.branches=branches;this.products=products;
        this.stock=stock;this.movements=movements;this.users=users;this.assignments=assignments;
        this.customers=customers;this.audit=audit;this.jdbc=jdbc;
    }
    private boolean admin(TenantUserPrincipal actor) { return actor.getRole()==UserRole.OWNER || actor.getRole()==UserRole.ADMIN; }
    private void requireAdmin(TenantUserPrincipal actor) {
        if (!admin(actor)) throw error(HttpStatus.FORBIDDEN,"Only owners and administrators can link historical sales.");
    }
    private void requireBranch(TenantUserPrincipal actor,UUID branch) {
        if (!List.of(UserRole.OWNER,UserRole.ADMIN,UserRole.MANAGER,UserRole.STAFF).contains(actor.getRole()))
            throw error(HttpStatus.FORBIDDEN,"Sales are unavailable for this role.");
        if (admin(actor)) return;
        if (!assignments.existsByTenant_IdAndUser_IdAndBranch_Id(actor.getTenantId(),actor.getUserId(),branch))
            throw error(HttpStatus.FORBIDDEN,"You do not have access to this branch.");
    }
    private SalesOrderResponse replay(TenantUserPrincipal actor,SalesOrder order,CheckoutRequest request) {
        requireBranch(actor,order.getBranch().getId());
        if (!order.getBranch().getId().equals(request.branchId()) || !Objects.equals(order.getCustomerId(),request.customerId())
                || (order.getCheckoutRequest()!=null && !order.getCheckoutRequest().equals(request.toString())))
            throw error(HttpStatus.CONFLICT,"This checkout key was already used for different sale details. Check the existing sale before retrying.");
        return response(order);
    }
    @Transactional
    public SalesOrderResponse checkout(TenantUserPrincipal actor,CheckoutRequest request) {
        if (request.items()==null || request.items().isEmpty()) throw error(HttpStatus.BAD_REQUEST,"A sale must contain at least one product.");
        var existing=orders.findByTenant_IdAndIdempotencyKey(actor.getTenantId(),request.idempotencyKey());
        if (existing.isPresent()) return replay(actor,existing.get(),request);
        // Match receiving/transfers: branch first, then stock rows. Also serialize same-branch retries.
        Branch branch=branches.findTenantScopedBranchByIdForUpdate(request.branchId(),actor.getTenantId())
                .orElseThrow(()->error(HttpStatus.NOT_FOUND,"Branch not found."));
        requireBranch(actor,branch.getId());
        existing=orders.findByTenant_IdAndIdempotencyKey(actor.getTenantId(),request.idempotencyKey());
        if (existing.isPresent()) return replay(actor,existing.get(),request);
        if (branch.getStatus()!=BranchStatus.ACTIVE) throw error(HttpStatus.BAD_REQUEST,"Sales require an active branch.");
        Customer customer=null;
        if (request.customerId()!=null) {
            customer=customers.findByTenant_IdAndId(actor.getTenantId(),request.customerId())
                    .orElseThrow(()->error(HttpStatus.NOT_FOUND,"Customer not found for this business."));
            if (customer.getStatus()!=ContactStatus.ACTIVE) throw error(HttpStatus.BAD_REQUEST,"Choose an active customer or complete a walk-in sale.");
        }
        var seller=users.findTenantScopedUserById(actor.getUserId(),actor.getTenantId()).orElseThrow();
        BigDecimal total=BigDecimal.ZERO;
        List<Product> saleProducts=new ArrayList<>();
        Map<UUID,BigDecimal> requestedQuantities=new HashMap<>();
        for (var line:request.items()) {
            if (line.quantity()==null || line.quantity().signum()<=0) throw error(HttpStatus.BAD_REQUEST,"Sale quantities must be positive.");
            BigDecimal requested=requestedQuantities.merge(line.productId(),line.quantity(),BigDecimal::add);
            var product=products.findTenantScopedProductById(line.productId(),actor.getTenantId()).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Product not found."));
            if (product.getStatus()!=ProductStatus.ACTIVE) throw error(HttpStatus.BAD_REQUEST,"Product is not active.");
            var level=stock.findStockLevelForUpdate(actor.getTenantId(),branch.getId(),product.getId())
                    .orElseThrow(()->error(HttpStatus.BAD_REQUEST,"This product is not stocked at the selected branch."));
            if (level.getQuantity().compareTo(requested)<0) throw error(HttpStatus.BAD_REQUEST,"Insufficient stock for "+product.getName()+".");
            total=total.add(product.getUnitPrice().multiply(line.quantity()));saleProducts.add(product);
        }
        BigDecimal rounded=total.setScale(2,RoundingMode.HALF_UP);
        var order=new SalesOrder(branch.getTenant(),branch,seller,customer==null?request.customerName():customer.getName(),
                customer==null?request.customerPhone():customer.getPhone(),OrderStatus.COMPLETED,rounded,request.idempotencyKey());
        order.linkCustomer(customer==null?null:customer.getId());order.setCheckoutRequest(request.toString());orders.save(order);
        for (int index=0;index<request.items().size();index++) {
            var line=request.items().get(index);var product=saleProducts.get(index);
            var level=stock.findStockLevelForUpdate(actor.getTenantId(),branch.getId(),product.getId()).orElseThrow();
            level.applyQuantityChange(line.quantity().negate());stock.save(level);
            items.save(new SalesOrderItem(branch.getTenant(),order,product,line.quantity(),product.getUnitPrice()));
            movements.save(new StockMovement(branch.getTenant(),branch,product,StockMovementType.SALE,line.quantity().negate(),level.getQuantity(),order.getId().toString(),"Sale checkout",seller));
        }
        payments.save(new SalesPayment(branch.getTenant(),order,request.paymentMethod(),rounded,request.idempotencyKey()));
        return response(order);
    }
    private Specification<SalesOrder> matching(TenantUserPrincipal actor,String search,OrderStatus status) {
        var scope=SalesScope.visibleTo(actor);
        if (status!=null) scope=scope.and((root,query,builder)->builder.equal(root.get("status"),status));
        if (search!=null && !search.isBlank()) {
            String pattern="%"+search.trim().toLowerCase(Locale.ROOT)+"%";
            scope=scope.and((root,query,builder)->builder.or(builder.like(builder.lower(root.get("customerName")),pattern),
                    builder.like(builder.lower(root.get("customerPhone")),pattern),builder.like(builder.lower(root.get("idempotencyKey")),pattern),
                    builder.like(builder.lower(((org.hibernate.query.criteria.JpaExpression<UUID>)root.<UUID>get("id")).cast(String.class)),pattern)));
        }
        return scope;
    }
    @Transactional(readOnly=true)
    public Page<SalesOrderResponse> list(TenantUserPrincipal actor,String search,OrderStatus status,int page,int size) {
        return orders.findAll(matching(actor,search,status),PageRequest.of(Math.max(0,page),Math.min(Math.max(size,1),100),Sort.by(Sort.Direction.DESC,"createdAt").and(Sort.by("id")))).map(this::response);
    }
    @Transactional(readOnly=true)
    public Page<SalesOrderResponse> unlinked(TenantUserPrincipal actor,String search,int page) {
        requireAdmin(actor);
        if (page<0 || page>100000 || (search!=null && search.length()>254)) throw error(HttpStatus.BAD_REQUEST,"Invalid sale filters.");
        var scope=matching(actor,search,null).and((root,query,builder)->builder.isNull(root.get("customerId")));
        return orders.findAll(scope,PageRequest.of(page,10,Sort.by(Sort.Direction.DESC,"createdAt").and(Sort.by("id")))).map(this::response);
    }
    public record CustomerChoice(UUID id,String name,String phone) {}
    @Transactional(readOnly=true)
    public Page<CustomerChoice> customerChoices(TenantUserPrincipal actor,UUID branchId,String search,int page) {
        requireBranch(actor,branchId);
        branches.findTenantScopedBranchById(branchId,actor.getTenantId()).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Branch not found."));
        if (page<0 || page>100000 || search.length()>150) throw error(HttpStatus.BAD_REQUEST,"Invalid customer search.");
        String term=search.trim();
        if (term.length()<2) return Page.empty(PageRequest.of(page,10));
        String where=" WHERE tenant_id=? AND status='ACTIVE' AND (position(lower(?) in lower(name))>0 OR position(lower(?) in lower(coalesce(phone,'')))>0)";
        long count=jdbc.queryForObject("SELECT count(*) FROM customers"+where,Long.class,actor.getTenantId(),term,term);
        var rows=jdbc.query("SELECT id,name,phone FROM customers"+where+" ORDER BY lower(name),id LIMIT 10 OFFSET ?",
                (rs,index)->new CustomerChoice(rs.getObject("id",UUID.class),rs.getString("name"),rs.getString("phone")),actor.getTenantId(),term,term,page*10);
        return new PageImpl<>(rows,PageRequest.of(page,10),count);
    }
    @Transactional
    public SalesOrderResponse linkCustomer(TenantUserPrincipal actor,UUID id,UUID customerId) {
        requireAdmin(actor);
        var order=orders.findByTenant_IdAndId(actor.getTenantId(),id).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Sale not found."));
        entityManager.lock(order,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(order);
        var customer=customers.findByTenant_IdAndId(actor.getTenantId(),customerId).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Customer not found."));
        if (order.getCustomerId()!=null) {
            if (order.getCustomerId().equals(customerId)) return response(order);
            throw error(HttpStatus.CONFLICT,"This sale is already linked to another customer.");
        }
        order.linkCustomer(customer.getId());orders.saveAndFlush(order);
        audit.record(actor.getTenantId(),order.getBranch().getId(),"SALE_CUSTOMER_LINKED",id,null,customerId.toString(),"Historical sale linked to a customer record");
        // Keep original name/phone snapshots on historical sales.
        return response(order);
    }
    @Transactional(readOnly=true)
    public SalesOrderDetailResponse detail(TenantUserPrincipal actor,UUID id) {
        var order=orders.findByTenant_IdAndId(actor.getTenantId(),id).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Order not found."));requireBranch(actor,order.getBranch().getId());
        var lines=items.findAllByTenant_IdAndOrder_Id(actor.getTenantId(),id).stream().map(item->new SalesOrderDetailResponse.Item(item.getProduct().getId(),item.getProduct().getName(),item.getProduct().getSku(),item.getQuantity(),item.getUnitPrice(),item.getLineTotal())).toList();
        return new SalesOrderDetailResponse(order.getId(),order.getBranch().getId(),order.getCustomerName(),order.getCustomerPhone(),order.getStatus(),order.getTotalAmount(),order.getCreatedAt(),lines,order.getCustomerId());
    }
    @Transactional
    public SalesOrderResponse updateStatus(TenantUserPrincipal actor,UUID id,OrderStatus status) {
        var order=orders.findByTenant_IdAndId(actor.getTenantId(),id).orElseThrow(()->error(HttpStatus.NOT_FOUND,"Order not found."));requireBranch(actor,order.getBranch().getId());
        if (order.getStatus()==OrderStatus.COMPLETED || order.getStatus()==OrderStatus.CANCELLED) throw error(HttpStatus.BAD_REQUEST,"This order can no longer change status.");
        order.setStatus(status);return response(order);
    }
    @Transactional(readOnly=true)
    public SalesSummaryResponse summary(TenantUserPrincipal actor) {
        var builder=entityManager.getCriteriaBuilder();var query=builder.createQuery(Object[].class);var root=query.from(SalesOrder.class);
        var completed=builder.equal(root.get("status"),OrderStatus.COMPLETED);
        query.multiselect(builder.sum(builder.<BigDecimal>selectCase().when(completed,root.<BigDecimal>get("totalAmount")).otherwise(BigDecimal.ZERO)),
                builder.sum(builder.<Long>selectCase().when(completed,1L).otherwise(0L)),
                builder.sum(builder.<Long>selectCase().when(builder.equal(root.get("status"),OrderStatus.PENDING),1L).otherwise(0L)),builder.count(root));
        query.where(SalesScope.visibleTo(actor).toPredicate(root,query,builder));Object[] totals=entityManager.createQuery(query).getSingleResult();
        BigDecimal revenue=totals[0]==null?BigDecimal.ZERO:(BigDecimal)totals[0];long count=totals[1]==null?0:((Number)totals[1]).longValue();
        return new SalesSummaryResponse(revenue,count,totals[2]==null?0:((Number)totals[2]).longValue(),count==0?BigDecimal.ZERO:revenue.divide(BigDecimal.valueOf(count),2,RoundingMode.HALF_UP),((Number)totals[3]).longValue());
    }
    private SalesOrderResponse response(SalesOrder order) { return new SalesOrderResponse(order.getId(),order.getBranch().getId(),order.getCustomerName(),order.getStatus(),order.getTotalAmount(),order.getCreatedAt(),order.getCustomerId(),order.getBranch().getName(),order.getCustomerPhone()); }
    private ResponseStatusException error(HttpStatus status,String message) { return new ResponseStatusException(status,message); }
}
