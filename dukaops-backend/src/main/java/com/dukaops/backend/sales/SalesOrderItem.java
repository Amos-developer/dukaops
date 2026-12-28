package com.dukaops.backend.sales;
import java.math.BigDecimal; import java.util.UUID; import com.dukaops.backend.product.Product; import com.dukaops.backend.tenant.Tenant; import jakarta.persistence.*;
@Entity @Table(name="sales_order_items") public class SalesOrderItem {
 @Id private UUID id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="tenant_id") private Tenant tenant;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="order_id") private SalesOrder order;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="product_id") private Product product;
 private BigDecimal quantity,unitPrice,lineTotal;
 @Column(name="unit_cost",precision=12,scale=2) private BigDecimal unitCost;
 @Column(name="cost_total",precision=26,scale=2) private BigDecimal costTotal;
 protected SalesOrderItem(){}
 public SalesOrderItem(Tenant tenant,SalesOrder order,Product product,BigDecimal quantity,BigDecimal price) {
  id=UUID.randomUUID();this.tenant=tenant;this.order=order;this.product=product;this.quantity=quantity;unitPrice=price;lineTotal=price.multiply(quantity);
  unitCost=product.getCostPrice();costTotal=unitCost==null?null:unitCost.multiply(quantity).setScale(2,java.math.RoundingMode.HALF_UP);
 }
 public Product getProduct(){return product;} public BigDecimal getQuantity(){return quantity;}
 public BigDecimal getUnitPrice(){return unitPrice;} public BigDecimal getLineTotal(){return lineTotal;}
 public BigDecimal getUnitCost(){return unitCost;} public BigDecimal getCostTotal(){return costTotal;}
}
