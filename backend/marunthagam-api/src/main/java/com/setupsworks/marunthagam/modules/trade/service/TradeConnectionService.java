package com.setupsworks.marunthagam.modules.trade.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.trade.domain.InviteCodes;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The link between a distributor and a retailer (MKT-03). Both have to agree: the distributor makes a one-time code for
 * one of its customers, the retailer enters it and says which of its suppliers that is. Either can end it at any time.
 * A business sees only its own side: never the other's customer or supplier record.
 */
@Service
public class TradeConnectionService {

    public static final String MANAGE = "trade.connection.manage";
    public static final String VIEW = "purchase.order.view";
    private static final String DISTRIBUTOR = "DISTRIBUTOR";
    private static final String RETAILER = "RETAILER";

    private final TradeConnectionStore store;
    private final CustomerLookup customers;
    private final SupplierLookup suppliers;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TradeProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    TradeConnectionService(TradeConnectionStore store, CustomerLookup customers, SupplierLookup suppliers,
            BranchDirectory branches, BranchAccess branchAccess, TenantFacade tenants, PermissionChecker permissions,
            AuditRecorder audit, TradeProperties properties, PlatformTransactionManager transactions, Clock clock) {
        this.store = store;
        this.customers = customers;
        this.suppliers = suppliers;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.tenants = tenants;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    @Schema(name = "TradeDistributor", description = "A distributor this business orders from")
    public record Distributor(UUID id, String name, UUID supplierId, String supplierName, String status, Instant joinedAt,
            Instant endedAt, long version) {
    }

    @Schema(name = "TradeRetailer", description = "A retailer this business takes online orders from. status: INVITED, EXPIRED, ACTIVE, ENDED")
    public record Retailer(UUID id, UUID customerId, String customerName, String retailerName, UUID branchId,
            String branchName, boolean showStockQty, String status, Instant codeExpiresAt, Instant joinedAt,
            Instant endedAt, long version) {
    }

    @Schema(name = "TradeBranchOption")
    public record BranchOption(UUID id, String name) {
    }

    @Schema(name = "TradeConnections", description = "retailers and branches are empty without trade.connection.manage")
    public record Connections(List<Distributor> distributors, List<Retailer> retailers, List<BranchOption> branches, int inviteDays) {
    }

    @Schema(name = "TradeInvite", description = "The code is shown this once; only its hash is kept")
    public record Invite(UUID id, String code, Instant expiresAt, String customerName) {
    }

    @Transactional(readOnly = true)
    public Connections list() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Row> mine = store.asRetailer(tenantId);
        Map<UUID, String> names = suppliers.names(tenantId, mine.stream().map(Row::supplierId).distinct().toList());
        List<Distributor> distributors = mine.stream().map(r -> distributor(r, names.get(r.supplierId()))).toList();
        if (!permissions.has(MANAGE)) {
            return new Connections(distributors, List.of(), List.of(), properties.inviteDays());
        }
        Map<UUID, String> branchNames = branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
        List<Retailer> retailers = store.asDistributor(tenantId).stream()
                .map(r -> retailer(r, customers.find(tenantId, r.customerId()).map(CustomerRef::name).orElse(""),
                        branchNames.get(r.branchId()))).toList();
        return new Connections(distributors, retailers, usable(tenantId).stream()
                .map(b -> new BranchOption(b.id(), b.name())).toList(), properties.inviteDays());
    }

    @Transactional
    public Invite invite(UUID customerId, UUID branchId, boolean showStockQty) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        CustomerRef customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!customer.active() || customer.merged()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_CUSTOMER_INACTIVE",
                    customer.name() + " is not active, so you can't invite them.").setProperty("field", "customerId");
        }
        if (usable(tenantId).stream().noneMatch(b -> b.id().equals(branchId))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_BRANCH_INVALID",
                    "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        Instant now = clock.instant();
        if (store.customerBusy(tenantId, customerId, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_CUSTOMER_LINKED",
                    customer.name() + " already has an open code or a link. End it first to make a new one.");
        }
        String code = InviteCodes.next();
        UUID id = Uuids.v7();
        Instant expires = now.plus(Duration.ofDays(properties.inviteDays()));
        store.insert(id, tenantId, branchId, customerId, tenants.displayName(tenantId).orElse("Distributor"), showStockQty,
                hash(code), expires, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TRADE_CONNECTION, id,
                "Invited " + customer.name() + " to order online").after(Map.of("customerId", customerId.toString(),
                        "branchId", branchId.toString(), "showStockQty", showStockQty)));
        return new Invite(id, code, expires, customer.name());
    }

    /**
     * Not {@code @Transactional}: the invite belongs to the distributor, so it is found and accepted in a transaction of
     * its own with RLS bypassed. The code, which only the invited retailer was given, is what allows that one row.
     */
    public Distributor join(String typedCode, UUID supplierId) {
        permissions.require(MANAGE);
        UUID me = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        SupplierRef supplier = suppliers.find(me, supplierId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!supplier.active() || supplier.merged()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_SUPPLIER_INACTIVE",
                    supplier.name() + " is not active. Choose an active supplier.").setProperty("field", "supplierId");
        }
        String myName = tenants.displayName(me).orElse("Retailer");
        UUID id = TenantContext.callAs(me, null, () -> TenantContext.callAsSystem(() -> tx.execute(s -> {
            Instant now = clock.instant();
            Row invite = store.lockByCode(hash(typedCode), now).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_CODE_INVALID",
                    "This code isn't right, was already used or has expired. Ask the distributor for a new one.")
                    .setProperty("field", "code"));
            if (invite.distributorId().equals(me)) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_OWN_CODE",
                        "This is your own code. Give it to the retailer you invited.").setProperty("field", "code");
            }
            if (store.linked(invite.distributorId(), me)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_ALREADY_LINKED",
                        "You are already linked with " + invite.distributorName() + ".");
            }
            store.join(invite.id(), me, myName, supplierId, now);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_CONNECTION, invite.id(),
                    "Linked with distributor " + invite.distributorName()).after(Map.of("supplierId", supplierId.toString()))
                    .by(me, userId));
            OtherBusiness.unnamed(() -> {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_CONNECTION, invite.id(),
                        myName + " joined online ordering").by(invite.distributorId(), null));
                return null;
            });
            return invite.id();
        })));
        return distributor(store.find(me, id, false).orElseThrow(), supplier.name());
    }

    /** Whether the retailer sees how much is in stock, or only whether there is any. */
    @Transactional
    public Retailer showStock(UUID id, boolean showQty, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = locked(tenantId, id, ifMatch);
        if (!row.distributorId().equals(tenantId)) {
            throw notFound();
        }
        store.showStock(tenantId, id, showQty, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_CONNECTION, id, "Changed what a linked retailer sees of the stock")
                .before(Map.of("showStockQty", row.showStockQty())).after(Map.of("showStockQty", showQty)));
        Row after = store.find(tenantId, id, false).orElseThrow();
        return retailer(after, customers.find(tenantId, after.customerId()).map(CustomerRef::name).orElse(""),
                branches.branches(tenantId).stream().filter(b -> b.id().equals(after.branchId())).map(BranchSummary::name).findFirst().orElse(null));
    }

    /** Either side. Orders already sent stay with the distributor; nothing new can be sent. */
    public void end(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID me = TenantContext.requireTenantId();
        Row ended = tx.execute(s -> {
            Row row = locked(me, id, ifMatch);
            String side = row.distributorId().equals(me) ? DISTRIBUTOR : RETAILER;
            store.end(id, side, clock.instant());
            String other = DISTRIBUTOR.equals(side) ? row.retailerName() : row.distributorName();
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_CONNECTION, id,
                    other == null ? "Cancelled an online ordering code" : "Ended online ordering with " + other)
                    .before(Map.of("status", row.status())).after(Map.of("status", "ENDED")));
            return row;
        });
        if (ended.retailerId() != null) {
            boolean iAmDistributor = ended.distributorId().equals(me);
            UUID other = iAmDistributor ? ended.retailerId() : ended.distributorId();
            String myName = iAmDistributor ? ended.distributorName() : ended.retailerName();
            OtherBusiness.call(other, () -> {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_CONNECTION, id, myName + " ended online ordering"));
                return null;
            });
        }
    }

    private Row locked(UUID tenantId, UUID id, String ifMatch) {
        Row row = store.find(tenantId, id, true).orElseThrow(TradeConnectionService::notFound);
        if (Versions.fromIfMatch(ifMatch) != row.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if ("ENDED".equals(row.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_LINK_ENDED", "This link has already ended.");
        }
        return row;
    }

    /** The branches the signed-in person works at. */
    List<BranchSummary> usable(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> mine.contains(b.id())).toList();
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "TRADE_LINK_NOT_FOUND", "This link doesn't exist.");
    }

    private static String hash(String code) {
        return OneTimeTokens.sha256Hex(InviteCodes.normalise(code));
    }

    private static Distributor distributor(Row r, String supplierName) {
        return new Distributor(r.id(), r.distributorName(), r.supplierId(), supplierName, r.status(), r.joinedAt(), r.endedAt(), r.version());
    }

    private Retailer retailer(Row r, String customerName, String branchName) {
        boolean expired = "INVITED".equals(r.status()) && !r.codeExpiresAt().isAfter(clock.instant());
        return new Retailer(r.id(), r.customerId(), customerName, r.retailerName(), r.branchId(), branchName,
                r.showStockQty(), expired ? "EXPIRED" : r.status(), r.codeExpiresAt(), r.joinedAt(), r.endedAt(), r.version());
    }
}
