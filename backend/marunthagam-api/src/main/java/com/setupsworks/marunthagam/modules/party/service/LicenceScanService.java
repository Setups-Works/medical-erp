package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The scan of one licence of a supplier or customer (PTY-19): PDF, JPEG or PNG. Seeing it needs the party's view
 * permission, uploading its create permission. A new upload replaces what the licence points at. Audited.
 */
@Service
public class LicenceScanService {

    static final long MAX_BYTES = 5L * 1024 * 1024;

    private final PartyLicenceStore store;
    private final FileStore files;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    LicenceScanService(PartyLicenceStore store, FileStore files, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.files = files;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void upload(UUID partyId, UUID licenceId, String fileName, byte[] bytes) {
        UUID tenantId = TenantContext.requireTenantId();
        PartyLicenceStore.Scanned licence = licence(tenantId, partyId, licenceId);
        if (licence.merged()) {
            throw PartyErrors.merged();
        }
        boolean supplier = "SUPPLIER".equals(licence.partyType());
        permissions.require(supplier ? PartyPermissions.SUPPLIER_CREATE : PartyPermissions.CUSTOMER_CREATE);
        StoredFileInfo saved = files.put("PARTY_LICENCE", fileName, bytes,
                Set.of(FileKind.PDF, FileKind.JPEG, FileKind.PNG), MAX_BYTES);
        store.setScan(tenantId, licenceId, saved.id(), TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, supplier ? AuditEntity.SUPPLIER : AuditEntity.CUSTOMER, partyId,
                "Uploaded a licence scan for " + licence.partyName())
                .after(Map.of("licenceNumber", licence.number(), "scanFileId", saved.id())));
    }

    @Transactional(readOnly = true)
    public StoredFileContent open(UUID partyId, UUID licenceId) {
        UUID tenantId = TenantContext.requireTenantId();
        PartyLicenceStore.Scanned licence = licence(tenantId, partyId, licenceId);
        permissions.require("SUPPLIER".equals(licence.partyType()) ? PartyPermissions.SUPPLIER_VIEW : PartyPermissions.CUSTOMER_VIEW);
        if (licence.scanFileId() == null) {
            throw notFound("PARTY_LICENCE_SCAN_NOT_FOUND", "No scan has been uploaded for this licence.");
        }
        return files.get(licence.scanFileId())
                .orElseThrow(() -> notFound("PARTY_LICENCE_SCAN_NOT_FOUND", "This scan is no longer available."));
    }

    private PartyLicenceStore.Scanned licence(UUID tenantId, UUID partyId, UUID licenceId) {
        return store.find(tenantId, partyId, licenceId)
                .orElseThrow(() -> notFound("PARTY_LICENCE_NOT_FOUND", "This licence doesn't exist."));
    }

    private static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(HttpStatus.NOT_FOUND, code, message);
    }
}
