package com.setupsworks.marunthagam.modules.party.service;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.party.domain.Party;
import com.setupsworks.marunthagam.modules.party.domain.PartyLicence;
import com.setupsworks.marunthagam.modules.party.repository.PartyLicenceRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The scan of one licence of a supplier or customer (PTY-19): PDF, JPEG or PNG. Seeing it needs the party's view
 * permission, uploading its create permission; which of the two pairs depends on the party, so that is checked here. A new upload replaces what the licence points at. Audited.
 */
@Service
public class LicenceScanService {

    static final long MAX_BYTES = 5L * 1024 * 1024;

    private final PartyLicenceRepository licences;
    private final FileStore files;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    LicenceScanService(PartyLicenceRepository licences, FileStore files, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.licences = licences;
        this.files = files;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void upload(UUID partyId, UUID licenceId, String fileName, byte[] bytes) {
        PartyLicence licence = licence(partyId, licenceId);
        Party party = licence.getParty();
        if (party.isMerged()) {
            throw PartyErrors.merged();
        }
        permissions.require(party.isSupplier() ? PartyPermissions.SUPPLIER_CREATE : PartyPermissions.CUSTOMER_CREATE);
        StoredFileInfo saved = files.put("PARTY_LICENCE", fileName, bytes,
                Set.of(FileKind.PDF, FileKind.JPEG, FileKind.PNG), MAX_BYTES);
        licence.changeScan(saved.id(), TenantContext.userId().orElse(null), clock.instant());
        licences.saveAndFlush(licence);
        audit.record(AuditEvent.of(AuditAction.UPDATE, PartyAccess.auditEntity(party), partyId,
                "Uploaded a licence scan for " + party.getName())
                .after(Map.of("licenceNumber", licence.getNumber(), "scanFileId", saved.id())));
    }

    @Transactional(readOnly = true)
    public StoredFileContent open(UUID partyId, UUID licenceId) {
        PartyLicence licence = licence(partyId, licenceId);
        permissions.require(licence.getParty().isSupplier() ? PartyPermissions.SUPPLIER_VIEW
                : PartyPermissions.CUSTOMER_VIEW);
        if (licence.getScanFileId() == null) {
            throw notFound("PARTY_LICENCE_SCAN_NOT_FOUND", "No scan has been uploaded for this licence.");
        }
        return files.get(licence.getScanFileId())
                .orElseThrow(() -> notFound("PARTY_LICENCE_SCAN_NOT_FOUND", "This scan is no longer available."));
    }

    private PartyLicence licence(UUID partyId, UUID licenceId) {
        return licences.findOne(TenantContext.requireTenantId(), partyId, licenceId)
                .orElseThrow(() -> notFound("PARTY_LICENCE_NOT_FOUND", "This licence doesn't exist."));
    }

    private static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, code, message);
    }
}
