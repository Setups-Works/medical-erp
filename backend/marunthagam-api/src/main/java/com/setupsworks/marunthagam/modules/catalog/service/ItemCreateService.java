package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The one way a medicine is added (catalog rule 3 aside, nothing else inserts into {@code item}): the code must be
 * free in the tenant (ignoring case), the medicine is stored and a CREATE ITEM entry with its values is audited, all
 * in the caller's transaction. The medicine import creates through here; the Add medicine page will too.
 *
 * <p>No permission check here on purpose: the caller has already checked {@code catalog.item.manage} (the Import centre
 * checks it when the job is uploaded and approved, and the worker thread that creates the rows has no sign-in of its
 * own). The values arrive already tidied and validated by the caller ({@link ItemFieldRules}); the table's CHECKs are the
 * last line of defence.
 */
@Service
public class ItemCreateService {

    private final ItemStore store;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemCreateService(ItemStore store, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * @param manufacturerName the manufacturer's name for the audit entry (the id is in {@code values})
     * @return the new medicine's id
     * @throws MarunthagamException 409 CATALOG_ITEM_CODE_TAKEN
     */
    @Transactional
    public UUID create(ItemStore.Values values, String manufacturerName) {
        UUID tenantId = TenantContext.requireTenantId();
        if (values.code() != null && store.codeTaken(tenantId, values.code(), new UUID(0, 0))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_ITEM_CODE_TAKEN", ItemFieldRules.CODE_TAKEN_MESSAGE);
        }
        UUID id = Uuids.v7();
        store.insert(tenantId, id, values, TenantContext.userId().orElse(null), clock.instant());
        Map<String, Object> after = ItemEditService.auditValues(values, manufacturerName);
        after.values().removeIf(java.util.Objects::isNull);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM, id, "Added medicine " + values.name())
                .after(after));
        return id;
    }
}
