package com.setupsworks.marunthagam.modules.fieldsales.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.fieldsales.repository.FieldVisitStore;
import com.setupsworks.marunthagam.modules.identity.api.StaffDirectory;
import com.setupsworks.marunthagam.modules.identity.api.StaffDirectory.Person;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Which login works as which salesman. */
@Service
public class SalesmanLoginService {

    @Schema(name = "SalesmanLogin", description = "userId empty: nobody works as this salesman yet")
    public record Login(UUID salesmanId, String salesmanCode, String salesmanName, UUID userId) {
    }

    @Schema(name = "SalesmanLoginPerson")
    public record Choice(UUID userId, String name, String email) {
    }

    @Schema(name = "SalesmanLogins", description = "people: active logins that may work as a salesman")
    public record Logins(List<Login> salesmen, List<Choice> people) {
    }

    private final FieldAccess access;
    private final FieldVisitStore store;
    private final SalesmanLookup salesmen;
    private final StaffDirectory staff;
    private final AuditRecorder audit;
    private final Clock clock;

    SalesmanLoginService(FieldAccess access, FieldVisitStore store, SalesmanLookup salesmen, StaffDirectory staff, AuditRecorder audit, Clock clock) {
        this.access = access;
        this.store = store;
        this.salesmen = salesmen;
        this.staff = staff;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Logins list() {
        access.require(FieldAccess.LOGINS);
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, UUID> linked = store.logins(tenantId);
        return new Logins(salesmen.activeSalesmen(tenantId).stream().map(s -> new Login(s.id(), s.code(), s.name(), linked.get(s.id()))).toList(),
                staff.withPermission(tenantId, FieldAccess.VISIT).stream().map(p -> new Choice(p.id(), p.name(), p.email())).toList());
    }

    /** {@code userId} null: nobody works as this salesman any more. */
    @Transactional
    public Logins set(UUID salesmanId, UUID userId) {
        access.require(FieldAccess.LOGINS);
        UUID tenantId = TenantContext.requireTenantId();
        SalesmanRef s = salesmen.find(tenantId, salesmanId).filter(SalesmanRef::active).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "FIELD_SALESMAN_NOT_FOUND", "This salesman doesn't exist or is inactive."));
        if (userId == null) {
            store.unlink(tenantId, salesmanId);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALESMAN_LOGIN, salesmanId, "No login works as salesman " + s.name() + " any more"));
            return list();
        }
        Person person = staff.withPermission(tenantId, FieldAccess.VISIT).stream().filter(p -> p.id().equals(userId)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "FIELD_LOGIN_INVALID",
                        "Choose an active person who may take field orders.").setProperty("field", "userId"));
        try {
            store.link(tenantId, salesmanId, userId, TenantContext.userId().orElse(null), clock.instant());
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "FIELD_LOGIN_TAKEN", person.name()
                    + " already works as another salesman. Remove that link first.").setProperty("field", "userId");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALESMAN_LOGIN, salesmanId, person.name() + " works as salesman " + s.name()));
        return list();
    }
}
