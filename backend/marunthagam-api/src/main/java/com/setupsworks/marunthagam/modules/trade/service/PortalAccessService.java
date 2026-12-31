package com.setupsworks.marunthagam.modules.trade.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.modules.trade.domain.InviteCodes;
import com.setupsworks.marunthagam.modules.trade.repository.PortalAccessStore;
import com.setupsworks.marunthagam.modules.trade.repository.PortalAccessStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Who may use the retailer portal (WHS-10). Staff of the distributor give a customer a one-time link; the retailer opens
 * it, chooses a password and from then on signs in with the shop code. A retailer is no Marunthagam user: the session made here
 * opens only the portal, for that one customer of that one business.
 *
 * <p>The retailer's side runs before a business is known, so it looks up the link, shop code or session with RLS
 * bypassed, outside any transaction; each of those is a secret only that retailer holds.
 */
@Service
public class PortalAccessService {

    /** What bcrypt can take, in bytes. */
    private static final int MAX_PASSWORD = 72;

    private final PortalAccessStore store;
    private final TradeConnectionService links;
    private final CustomerLookup customers;
    private final BranchDirectory branches;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final PasswordEncoder passwords;
    private final AuditRecorder audit;
    private final PortalProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;
    /** Compared for an unknown shop code, so the time taken doesn't tell which codes exist. */
    private final String nobody;

    PortalAccessService(PortalAccessStore store, TradeConnectionService links, CustomerLookup customers,
            BranchDirectory branches, TenantFacade tenants, PermissionChecker permissions, PasswordEncoder passwords,
            AuditRecorder audit, PortalProperties properties, PlatformTransactionManager transactions, Clock clock) {
        this.store = store;
        this.links = links;
        this.customers = customers;
        this.branches = branches;
        this.tenants = tenants;
        this.permissions = permissions;
        this.passwords = passwords;
        this.audit = audit;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
        this.nobody = passwords.encode(OneTimeTokens.newToken().substring(0, 32));
    }

    // ------------------------------------------------------------------ staff

    @Schema(name = "PortalAccess", description = "A customer who may use the retailer portal. status: INVITED (link not used yet), EXPIRED, ACTIVE, ENDED. "
            + "linkExpiresAt: an unused link is open until then")
    public record Access(UUID id, UUID customerId, String customerName, UUID branchId, String branchName, String shopCode,
            boolean showStockQty, String status, Instant linkExpiresAt, Instant lastSignInAt, Instant endedAt, long version) {
    }

    @Schema(name = "PortalAccesses")
    public record Accesses(List<Access> items) {
    }

    @Schema(name = "PortalLink", description = "The link is shown this once; only its hash is kept")
    public record Link(UUID id, String customerName, String shopCode, String link, Instant expiresAt) {
    }

    @Transactional(readOnly = true)
    public Accesses list() {
        permissions.require(TradeConnectionService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, String> branchNames = branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchSummary::id, BranchSummary::name));
        return new Accesses(store.all(tenantId).stream().map(r -> access(r, branchNames)).toList());
    }

    @Transactional
    public Link create(UUID customerId, UUID branchId, boolean showStockQty) {
        permissions.require(TradeConnectionService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerRef customer = activeCustomer(tenantId, customerId);
        if (links.usable(tenantId).stream().noneMatch(b -> b.id().equals(branchId))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_BRANCH_INVALID",
                    "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        if (store.openFor(tenantId, customerId).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PORTAL_CUSTOMER_HAS_ACCESS",
                    customer.name() + " already has portal access. Make a new link for it instead.").setProperty("field", "customerId");
        }
        Instant now = clock.instant();
        Instant expires = now.plus(properties.linkTtl());
        String token = OneTimeTokens.newToken();
        String code = InviteCodes.next();
        UUID id = Uuids.v7();
        store.insert(id, tenantId, customerId, branchId, code, showStockQty, OneTimeTokens.sha256Hex(token), expires,
                TenantContext.userId().orElse(null), now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PORTAL_ACCESS, id, "Gave " + customer.name() + " portal access")
                .after(Map.of("customerId", customerId.toString(), "branchId", branchId.toString(), "showStockQty", showStockQty)));
        return new Link(id, customer.name(), code, properties.linkBase() + token, expires);
    }

    /** For a lost link or a forgotten password. */
    @Transactional
    public Link newLink(UUID id, String ifMatch) {
        permissions.require(TradeConnectionService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = locked(tenantId, id, ifMatch);
        CustomerRef customer = activeCustomer(tenantId, row.customerId());
        Instant now = clock.instant();
        Instant expires = now.plus(properties.linkTtl());
        String token = OneTimeTokens.newToken();
        store.newLink(tenantId, id, OneTimeTokens.sha256Hex(token), expires, TenantContext.userId().orElse(null), now);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PORTAL_ACCESS, id, "Made a new portal link for " + customer.name()));
        return new Link(id, customer.name(), row.shopCode(), properties.linkBase() + token, expires);
    }

    @Transactional
    public Access showStock(UUID id, boolean showQty, String ifMatch) {
        permissions.require(TradeConnectionService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = locked(tenantId, id, ifMatch);
        store.showStock(tenantId, id, showQty, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PORTAL_ACCESS, id, "Changed what a portal customer sees of the stock")
                .before(Map.of("showStockQty", row.showStockQty())).after(Map.of("showStockQty", showQty)));
        return access(store.find(tenantId, id, false).orElseThrow(), branches.branches(tenantId).stream()
                .collect(Collectors.toMap(BranchSummary::id, BranchSummary::name)));
    }

    /** Signs the retailer out everywhere. Orders already placed stay. */
    @Transactional
    public void end(UUID id, String ifMatch) {
        permissions.require(TradeConnectionService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Row row = locked(tenantId, id, ifMatch);
        store.end(tenantId, id, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.REVOKE, AuditEntity.PORTAL_ACCESS, id, "Ended the portal access of "
                + customers.find(tenantId, row.customerId()).map(CustomerRef::name).orElse("a customer")));
    }

    // ------------------------------------------------------------------ retailer

    @Schema(name = "PortalLinkView", description = "What a one-time link is for")
    public record LinkView(String distributorName, String shopName, String shopCode, Instant expiresAt, int passwordMinLength) {
    }

    /** A new sign-in; the token goes into the cookie and is never in a response body. */
    public record SignedIn(String token) {
    }

    /** A signed-in retailer: one customer of one business. */
    public record Session(Row access, String distributorName, String shopName) {
    }

    public LinkView link(String token) {
        Row row = TenantContext.callAsSystem(() -> store.byLink(OneTimeTokens.sha256Hex(token), clock.instant(), false))
                .orElseThrow(PortalAccessService::badLink);
        Session s = session(row);
        return new LinkView(s.distributorName(), s.shopName(), row.shopCode(), row.linkExpiresAt(), properties.passwordMinLength());
    }

    /** Sets the password, signs out every other device and signs this one in. The link is used up. */
    public SignedIn useLink(String token, String password) {
        if (password == null || password.length() < properties.passwordMinLength() || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PORTAL_PASSWORD_LENGTH", "Use " + properties.passwordMinLength()
                    + " to " + MAX_PASSWORD + " characters.").setProperty("field", "password");
        }
        String hash = passwords.encode(password);
        Instant now = clock.instant();
        return TenantContext.callAsSystem(() -> tx.execute(s -> {
            Row row = store.byLink(OneTimeTokens.sha256Hex(token), now, true).orElseThrow(PortalAccessService::badLink);
            if (InviteCodes.normalise(password).equals(InviteCodes.normalise(row.shopCode()))) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PORTAL_PASSWORD_WEAK",
                        "Choose a password that isn't your shop code.").setProperty("field", "password");
            }
            session(row);
            store.activate(row.tenantId(), row.id(), hash, now);
            store.endSessions(row.tenantId(), row.id());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PORTAL_ACCESS, row.id(), "The retailer set a portal password")
                    .by(row.tenantId(), null));
            return open(row, now);
        }));
    }

    public SignedIn signIn(String shopCode, String password) {
        String code = InviteCodes.normalise(shopCode).replaceAll("(.{4})(?=.)", "$1-");
        Instant now = clock.instant();
        // The failure is counted in the transaction and thrown after it, so the count is kept.
        Attempt a = TenantContext.callAsSystem(() -> tx.execute(s -> {
            Row row = store.lockByShopCode(code).filter(Row::active).orElse(null);
            if (row == null) {
                passwords.matches(password, nobody);
                return new Attempt(null, wrong());
            }
            if (row.lockedUntil() != null && row.lockedUntil().isAfter(now)) {
                return new Attempt(null, new MarunthagamException(HttpStatus.LOCKED, "PORTAL_LOCKED",
                        "Too many wrong passwords. Try again later, or ask the distributor for a new link."));
            }
            if (!passwords.matches(password, row.passwordHash())) {
                int failed = row.failedAttempts() + 1;
                boolean lock = failed >= properties.maxFailedAttempts();
                store.failed(row.tenantId(), row.id(), lock ? 0 : failed, lock ? now.plus(properties.lockDuration()) : null);
                if (lock) {
                    audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PORTAL_ACCESS, row.id(),
                            "Portal sign-in locked after wrong passwords").by(row.tenantId(), null));
                }
                return new Attempt(null, wrong());
            }
            session(row);
            return new Attempt(open(row, now), null);
        }));
        if (a.refused() != null) {
            throw a.refused();
        }
        return a.signedIn();
    }

    private record Attempt(SignedIn signedIn, MarunthagamException refused) {
    }

    public void signOut(String token) {
        if (token != null && !token.isBlank()) {
            TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> store.closeSession(OneTimeTokens.sha256Hex(token))));
        }
    }

    /** Who is asking, checked on every request: an ended access or a customer made inactive stops working at once. */
    public Session require(String token) {
        Optional<Row> row = token == null || token.isBlank() ? Optional.empty()
                : TenantContext.callAsSystem(() -> store.bySession(OneTimeTokens.sha256Hex(token), clock.instant()));
        return session(row.orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED, "PORTAL_SIGN_IN_REQUIRED", "Please sign in.")));
    }

    private SignedIn open(Row row, Instant now) {
        String token = OneTimeTokens.newToken();
        store.openSession(Uuids.v7(), row.tenantId(), row.id(), OneTimeTokens.sha256Hex(token), now.plus(properties.sessionTtl()), now);
        store.signedIn(row.tenantId(), row.id(), now);
        return new SignedIn(token);
    }

    /** Read as the distributor's business: the row was found before one was known. */
    private Session session(Row row) {
        return TenantContext.callAs(row.tenantId(), null, () -> open(row));
    }

    private Session open(Row row) {
        String distributor = tenants.displayName(row.tenantId()).orElse("The distributor");
        CustomerRef customer = customers.find(row.tenantId(), row.customerId()).filter(c -> c.active() && !c.merged()).orElse(null);
        if (customer == null || !tenants.isActive(row.tenantId())) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PORTAL_CLOSED", distributor + " isn't taking your orders here just now. Please call them.");
        }
        return new Session(row, distributor, customer.name());
    }

    // ------------------------------------------------------------------ helpers

    private CustomerRef activeCustomer(UUID tenantId, UUID customerId) {
        CustomerRef customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!customer.active() || customer.merged()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_CUSTOMER_INACTIVE",
                    customer.name() + " is not active, so you can't give them access.").setProperty("field", "customerId");
        }
        return customer;
    }

    private Row locked(UUID tenantId, UUID id, String ifMatch) {
        Row row = store.find(tenantId, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PORTAL_ACCESS_NOT_FOUND", "This portal access doesn't exist."));
        if (Versions.fromIfMatch(ifMatch) != row.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (row.ended()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PORTAL_ACCESS_ENDED", "This portal access has already ended.");
        }
        return row;
    }

    private Access access(Row r, Map<UUID, String> branchNames) {
        boolean expired = "INVITED".equals(r.status()) && !r.linkExpiresAt().isAfter(clock.instant());
        return new Access(r.id(), r.customerId(), customers.find(r.tenantId(), r.customerId()).map(CustomerRef::name).orElse(""),
                r.branchId(), branchNames.get(r.branchId()), r.shopCode(), r.showStockQty(), expired ? "EXPIRED" : r.status(),
                r.linkExpiresAt(), r.lastSignInAt(), r.endedAt(), r.version());
    }

    private static MarunthagamException badLink() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PORTAL_LINK_INVALID",
                "This link was already used or has expired. Ask the distributor for a new one.");
    }

    private static MarunthagamException wrong() {
        return new MarunthagamException(HttpStatus.UNAUTHORIZED, "PORTAL_SIGN_IN_WRONG", "The shop code or password is wrong.");
    }
}
