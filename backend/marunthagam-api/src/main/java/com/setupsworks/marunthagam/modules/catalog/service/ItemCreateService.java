package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemProductFields;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * How the medicine import adds a medicine: the code must be free in the tenant (ignoring case), the medicine is stored
 * and a CREATE ITEM entry with its values is audited, all in the caller's transaction.
 *
 * <p>No permission check here on purpose: the Import centre checks {@code catalog.item.manage} when the job is uploaded
 * and approved, and the worker thread that creates the rows has no sign-in of its own. The values arrive already tidied
 * and validated by the caller ({@link ItemFieldRules}); the table's CHECKs are the last line of defence.
 */
@Service
public class ItemCreateService {

    private final ItemRepository items;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemCreateService(ItemRepository items, AuditRecorder audit, Clock clock) {
        this.items = items;
        this.audit = audit;
        this.clock = clock;
    }

    /** The new medicine's id, or 409 CATALOG_ITEM_CODE_TAKEN, which refuses that row and not the whole file. */
    @Transactional(noRollbackFor = MarunthagamException.class)
    public UUID create(ItemDetails details) {
        UUID tenantId = TenantContext.requireTenantId();
        if (details.code() != null && items.codeInUse(tenantId, details.code())) {
            throw ItemTexts.codeTaken();
        }
        Item item = items.saveAndFlush(new Item(tenantId, details, ItemGroups.NONE, ItemProductFields.DEFAULT,
                TenantContext.userId().orElse(null), clock.instant()));
        Map<String, Object> after = ItemTexts.auditValues(details);
        after.values().removeIf(Objects::isNull);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM, item.getId(),
                "Added medicine " + details.name()).after(after));
        items.detach(item); // a file adds thousands in one transaction
        return item.getId();
    }
}
