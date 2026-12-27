package com.dukaops.backend.auth;

import java.math.BigDecimal;
import java.util.*;
import com.dukaops.backend.branch.*;
import com.dukaops.backend.branch.inventory.StockLevel;
import com.dukaops.backend.branch.inventory.repository.StockLevelRepository;
import com.dukaops.backend.product.*;
import com.dukaops.backend.sales.*;
import com.dukaops.backend.tenant.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoleCapabilitiesIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired TenantRepository tenants;
    @Autowired TenantUserRepository users;
    @Autowired BranchRepository branches;
    @Autowired TenantUserBranchAssignmentRepository assignments;
    @Autowired ProductRepository products;
    @Autowired StockLevelRepository stock;
    @Autowired SalesOrderRepository orders;
    @Autowired PasswordEncoder encoder;
    Tenant tenant;
    Branch assigned, hidden;
    Product product;
    TenantUser owner, admin, peerAdmin, manager, staff;

    @BeforeEach void setup() {
        tenant = tenants.saveAndFlush(new Tenant("Capability checks", "capabilities-" + UUID.randomUUID()));
        assigned = branches.saveAndFlush(new Branch(tenant, "Assigned", "ASSIGNED", true));
        hidden = branches.saveAndFlush(new Branch(tenant, "Hidden", "HIDDEN", false));
        owner = account(UserRole.OWNER); admin = account(UserRole.ADMIN); peerAdmin = account(UserRole.ADMIN);
        manager = account(UserRole.MANAGER); staff = account(UserRole.STAFF);
        for (var member : List.of(manager, staff)) assignments.saveAndFlush(new TenantUserBranchAssignment(tenant, member, assigned));
        product = products.saveAndFlush(new Product(tenant, "CAP-001", "Capability product", null, BigDecimal.TEN, BigDecimal.ONE));
        for (var branch : List.of(assigned, hidden)) {
            var level = new StockLevel(tenant, branch, product, BigDecimal.ONE);
            level.applyQuantityChange(new BigDecimal("30")); stock.saveAndFlush(level);
        }
        orders.saveAndFlush(new SalesOrder(tenant, assigned, owner, "Visible customer", null, OrderStatus.COMPLETED, BigDecimal.TEN, UUID.randomUUID().toString()));
        orders.saveAndFlush(new SalesOrder(tenant, hidden, owner, "Hidden customer", null, OrderStatus.COMPLETED, BigDecimal.TEN, UUID.randomUUID().toString()));
    }
    private TenantUser account(UserRole role) {
        return users.saveAndFlush(new TenantUser(tenant, "Test " + role, UUID.randomUUID() + "@example.com", encoder.encode("CurrentPassword123!"), role));
    }
    private TenantUserPrincipal principal(TenantUser member) {
        return new TenantUserPrincipal(member.getId(), tenant.getId(), member.getEmail(), member.getPasswordHash(), member.getRole(), true);
    }
    private String receipt(Branch branch) {
        return "{\"branchId\":\"" + branch.getId() + "\",\"productId\":\"" + product.getId() + "\",\"quantity\":2,\"notes\":\"Supplier delivery\"}";
    }
    @Test void ownersAndAdminsCanCreateCatalogueBranchesContactsAndTeamAccounts() throws Exception {
        for (var member : List.of(owner, admin)) {
            mvc.perform(post("/api/products").with(user(principal(member))).contentType("application/json")
                    .content("{\"sku\":\"NEW-" + member.getRole() + "\",\"name\":\"New catalogue product\",\"unitPrice\":10,\"costPrice\":5}"))
                    .andExpect(status().is2xxSuccessful());
            mvc.perform(post("/api/tenants/" + tenant.getId() + "/branches").with(user(principal(member))).contentType("application/json")
                    .content("{\"name\":\"New branch\",\"code\":\"NEW-" + member.getRole() + "\",\"isMain\":false}"))
                    .andExpect(status().isCreated());
            mvc.perform(post("/api/contacts/customers").with(user(principal(member))).contentType("application/json")
                    .content("{\"name\":\"New customer\",\"phone\":\"+255712345678\"}"))
                    .andExpect(status().isOk());
            mvc.perform(post("/api/contacts/suppliers").with(user(principal(member))).contentType("application/json")
                    .content("{\"businessName\":\"New supplier\",\"phone\":\"+255712345679\"}"))
                    .andExpect(status().isOk());
            mvc.perform(post("/api/team/users").with(user(principal(member))).contentType("application/json")
                    .content("{\"fullName\":\"New staff\",\"email\":\"" + UUID.randomUUID() + "@example.com\",\"password\":\"NewStaffPassword123!\",\"role\":\"STAFF\",\"branchIds\":[\"" + assigned.getId() + "\"]}"))
                    .andExpect(status().is2xxSuccessful());
        }
    }
    @Test void businessPreferencesCanBeChangedOnlyByOwnersAndAdmins() throws Exception {
        String preferences = "{\"currency\":\"TZS\",\"timezone\":\"Africa/Dar_es_Salaam\",\"dateFormat\":\"dd/MM/yyyy\"}";
        for (var member : List.of(owner, admin))
            mvc.perform(put("/api/settings/preferences").with(user(principal(member))).contentType("application/json").content(preferences)).andExpect(status().isOk());
        for (var member : List.of(manager, staff))
            mvc.perform(put("/api/settings/preferences").with(user(principal(member))).contentType("application/json").content(preferences)).andExpect(status().isForbidden());
    }
    @Test void everyRoleCanAuthenticateAndCompleteAnAssignedBranchSale() throws Exception {
        for (var member : List.of(owner, admin, manager, staff)) {
            mvc.perform(get("/api/auth/me").with(httpBasic(member.getEmail(), "CurrentPassword123!")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.role").value(member.getRole().name()));
            String sale = "{\"branchId\":\"" + assigned.getId() + "\",\"paymentMethod\":\"CASH\",\"idempotencyKey\":\"" + UUID.randomUUID()
                    + "\",\"items\":[{\"productId\":\"" + product.getId() + "\",\"quantity\":1}]}";
            mvc.perform(post("/api/sales/checkout").with(user(principal(member))).contentType("application/json").content(sale))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        }
    }
    @Test void delegatedRolesSeeOnlyAssignedBranches() throws Exception {
        for (var member : List.of(manager, staff)) {
            mvc.perform(get("/api/tenants/" + tenant.getId() + "/branches").with(user(principal(member))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(assigned.getId().toString()));
        }
        for (var member : List.of(owner, admin)) {
            mvc.perform(get("/api/tenants/" + tenant.getId() + "/branches").with(user(principal(member))))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        }
    }
    @Test void inventoryOperatorsCanReceiveAdjustAndSetReorderLevels() throws Exception {
        for (var member : List.of(owner, admin, manager)) {
            mvc.perform(post("/api/inventory/receipts").with(user(principal(member))).contentType("application/json").content(receipt(assigned))).andExpect(status().isOk());
            String adjustment = "{\"branchId\":\"" + assigned.getId() + "\",\"productId\":\"" + product.getId() + "\",\"quantityChange\":-1,\"notes\":\"Physical stock count\"}";
            mvc.perform(post("/api/inventory/adjustments").with(user(principal(member))).contentType("application/json").content(adjustment)).andExpect(status().isOk());
            mvc.perform(patch("/api/inventory/branches/" + assigned.getId() + "/stock/" + product.getId() + "/reorder-level")
                    .with(user(principal(member))).contentType("application/json").content("{\"reorderLevel\":5}")).andExpect(status().isOk());
        }
        mvc.perform(post("/api/inventory/receipts").with(user(principal(manager))).contentType("application/json").content(receipt(hidden))).andExpect(status().isForbidden());
        mvc.perform(post("/api/inventory/receipts").with(user(principal(staff))).contentType("application/json").content(receipt(assigned))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/inventory/branches/" + assigned.getId() + "/stock/" + product.getId() + "/reorder-level")
                .with(user(principal(staff))).contentType("application/json").content("{\"reorderLevel\":5}")).andExpect(status().isForbidden());
    }
    @Test void managersAndStaffCannotWriteTheCatalogueOrManageTeamAndContacts() throws Exception {
        for (var member : List.of(manager, staff)) {
            mvc.perform(post("/api/products").with(user(principal(member))).contentType("application/json").content("{}")).andExpect(status().isForbidden());
            mvc.perform(get("/api/team/users").with(user(principal(member)))).andExpect(status().isForbidden());
            mvc.perform(get("/api/contacts/customers").with(user(principal(member)))).andExpect(status().isForbidden());
        }
    }
    @Test void adminCannotDemoteSuspendOrReassignAnotherAdministrator() throws Exception {
        String base = "/api/team/users/" + peerAdmin.getId();
        mvc.perform(patch(base + "/role").with(user(principal(admin))).contentType("application/json").content("{\"role\":\"STAFF\"}")).andExpect(status().isForbidden());
        mvc.perform(patch(base + "/status").with(user(principal(admin))).contentType("application/json").content("{\"status\":\"SUSPENDED\"}")).andExpect(status().isForbidden());
        mvc.perform(put(base + "/branches").with(user(principal(admin))).contentType("application/json").content("{\"branchIds\":[]}")).andExpect(status().isForbidden());
        mvc.perform(put(base).with(user(principal(admin))).contentType("application/json").content("{\"fullName\":\"Demoted\",\"role\":\"STAFF\",\"branchIds\":[]}")).andExpect(status().isForbidden());
        assertEquals(UserRole.ADMIN, users.findById(peerAdmin.getId()).orElseThrow().getRole());
    }
    @Test void ownerCanManageAdminAndAdminCanManageStaff() throws Exception {
        mvc.perform(patch("/api/team/users/" + peerAdmin.getId() + "/role").with(user(principal(owner))).contentType("application/json").content("{\"role\":\"MANAGER\"}")).andExpect(status().isOk());
        mvc.perform(patch("/api/team/users/" + staff.getId() + "/role").with(user(principal(admin))).contentType("application/json").content("{\"role\":\"MANAGER\"}")).andExpect(status().isOk());
        mvc.perform(put("/api/team/users/" + staff.getId() + "/branches").with(user(principal(admin))).contentType("application/json").content("{\"branchIds\":[\"" + assigned.getId() + "\"]}")).andExpect(status().isOk());
    }
    @Test void everyRoleCanUpdateOwnProfileAndPasswordWithoutChangingPrivileges() throws Exception {
        for (var member : List.of(owner, admin, manager, staff)) {
            mvc.perform(put("/api/settings/profile").with(user(principal(member))).contentType("application/json").content("{\"fullName\":\"Updated name\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.role").value(member.getRole().name()));
            mvc.perform(put("/api/settings/change-password").with(user(principal(member))).contentType("application/json")
                    .content("{\"currentPassword\":\"CurrentPassword123!\",\"newPassword\":\"NextPassword123!\"}")).andExpect(status().isOk());
            assertTrue(encoder.matches("NextPassword123!", users.findById(member.getId()).orElseThrow().getPasswordHash()));
        }
    }
    @Test void suspendedStaffCannotSignIn() throws Exception {
        mvc.perform(patch("/api/team/users/" + staff.getId() + "/status").with(user(principal(admin))).contentType("application/json").content("{\"status\":\"SUSPENDED\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").with(httpBasic(staff.getEmail(), "CurrentPassword123!"))).andExpect(status().isUnauthorized());
    }
    @Test void managerSalesExportRespectsBranchAndDates() throws Exception {
        mvc.perform(get("/api/reports/export").param("branchId", assigned.getId().toString()).with(user(principal(manager))))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Visible customer"))).andExpect(content().string(not(containsString("Hidden customer"))));
        mvc.perform(get("/api/reports/export").param("branchId", assigned.getId().toString()).param("from", "2000-01-01T00:00:00Z").param("to", "2001-01-01T00:00:00Z").with(user(principal(manager))))
                .andExpect(status().isOk()).andExpect(content().string(not(containsString("Visible customer"))));
        mvc.perform(get("/api/reports/export").with(user(principal(manager)))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/export").param("branchId", hidden.getId().toString()).with(user(principal(manager)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports/export").with(user(principal(staff)))).andExpect(status().isForbidden());
        mvc.perform(get("/api/reports/export").param("type", "inventory").with(user(principal(owner)))).andExpect(status().isBadRequest());
    }
}
