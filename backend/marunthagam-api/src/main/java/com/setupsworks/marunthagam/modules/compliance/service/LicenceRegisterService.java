package com.setupsworks.marunthagam.modules.compliance.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.PartyLicences;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.OwnLicences;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Drug licence management (CMP-05, PTY-04, /compliance/licences): one register of the business's own licences (company and branch, drug retail / wholesale, FSSAI, narcotic) and its
 * parties' licences (retailers' and suppliers' drug licences, scans and reminders are on the party page) with each one's expiry status: EXPIRED (ended before today), EXPIRING (ends
 * within {@code meno.compliance.licences.expiring-days}, 30 by default, the same window the reminders start at) or VALID. Own licences are shown for the branches the viewer works at
 * plus the company's. The expiry alerts themselves are the notification centre's (NTF-05 for own licences, PTY-19 for parties'); blocking a sale to a retailer with an expired licence is the
 * tenant setting {@code sales.block_expired_retailer_licence} (off by default). Needs compliance.licence.view; read-only.
 */
@Service
public class LicenceRegisterService {

    @ConfigurationProperties("meno.compliance.licences")
    public record Properties(@DefaultValue("30") int expiringDays, @DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize) {
    }

    @Schema(name = "OwnLicenceRow")
    public record OwnRow(UUID id, String companyName, UUID branchId, String branchName, String kind, String kindLabel, String number, LocalDate validTo, String status, Long daysLeft) {
    }

    @Schema(name = "OwnLicenceRegister")
    public record OwnRegister(LocalDate today, int expiringDays, long expired, long expiring, List<OwnRow> items) {
    }

    @Schema(name = "PartyLicenceRow")
    public record PartyRow(UUID id, UUID partyId, String partyName, String partyType, String kind, String kindLabel, String form, String number, LocalDate validFrom, LocalDate validTo, String status, long daysLeft) {
    }

    @Schema(name = "PartyLicenceRegister")
    public record PartyRegister(LocalDate today, int expiringDays, List<PartyRow> items, int page, int size, long totalItems, int totalPages) {
    }

    static final String VIEW = "compliance.licence.view";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final OwnLicences own;
    private final PartyLicences parties;
    private final BranchAccess access;
    private final BranchDirectory branches;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final Clock clock;

    LicenceRegisterService(OwnLicences own, PartyLicences parties, BranchAccess access, BranchDirectory branches, Properties properties, PermissionChecker permissions, Clock clock) {
        this.own = own;
        this.parties = parties;
        this.access = access;
        this.branches = branches;
        this.properties = properties;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public OwnRegister own(String status) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = status(status);
        LocalDate today = today();
        Set<UUID> all = new HashSet<>();
        branches.branches(tenantId).forEach(b -> all.add(b.id()));
        Set<UUID> usable = access.usable(tenantId, TenantContext.userId().orElse(null), all);
        List<OwnRow> rows = own.list(tenantId).stream().filter(l -> l.branchId() == null || usable.contains(l.branchId())).map(l -> {
            String s = l.validTo() == null ? "VALID" : status(l.validTo(), today);
            return new OwnRow(l.id(), l.companyName(), l.branchId(), l.branchName(), l.kind(), l.kindLabel(), l.number(), l.validTo(), s, l.validTo() == null ? null : ChronoUnit.DAYS.between(today, l.validTo()));
        }).toList();
        long expired = rows.stream().filter(r -> r.status().equals("EXPIRED")).count();
        long expiring = rows.stream().filter(r -> r.status().equals("EXPIRING")).count();
        return new OwnRegister(today, properties.expiringDays(), expired, expiring, wanted == null ? rows : rows.stream().filter(r -> r.status().equals(wanted)).toList());
    }

    @Transactional(readOnly = true)
    public PartyRegister parties(String status, String q, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String wanted = status(status);
        LocalDate today = today();
        LocalDate edge = today.plusDays(properties.expiringDays());
        LocalDate from = null;
        LocalDate to = null;
        if ("EXPIRED".equals(wanted)) {
            to = today.minusDays(1);
        } else if ("EXPIRING".equals(wanted)) {
            from = today;
            to = edge;
        } else if ("VALID".equals(wanted)) {
            from = edge.plusDays(1);
        }
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        var found = parties.page(tenantId, like(q), from, to, pg * sz, sz);
        List<PartyRow> items = found.items().stream().map(l -> new PartyRow(l.id(), l.partyId(), l.partyName(), l.partyType(), l.kind(), l.kindLabel(), l.form(), l.number(), l.validFrom(), l.validTo(), status(l.validTo(), today),
                ChronoUnit.DAYS.between(today, l.validTo()))).toList();
        return new PartyRegister(today, properties.expiringDays(), items, pg, sz, found.totalItems(), (int) ((found.totalItems() + sz - 1) / sz));
    }

    private String status(LocalDate validTo, LocalDate today) {
        if (validTo.isBefore(today)) {
            return "EXPIRED";
        }
        return validTo.isAfter(today.plusDays(properties.expiringDays())) ? "VALID" : "EXPIRING";
    }

    private static String status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String s = value.trim().toUpperCase(Locale.ROOT);
        if (!s.equals("EXPIRED") && !s.equals("EXPIRING") && !s.equals("VALID")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "LICENCE_STATUS_INVALID", "Choose expired, expiring or valid.").setProperty("field", "status");
        }
        return s;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static String like(String q) {
        return q == null || q.isBlank() ? null : "%" + q.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
