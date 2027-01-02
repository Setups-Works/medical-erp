package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.tenancy.domain.Licence;
import com.setupsworks.marunthagam.modules.tenancy.repository.CompanyRepository;
import com.setupsworks.marunthagam.modules.tenancy.repository.LicenceRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The photo or PDF of one of the firm's own licences (AUT-07). It proves nothing by itself, so it is never required and may be
 * added or replaced after go-live too. A new upload replaces what the licence points at. Audited.
 */
@Service
public class OwnLicenceScanService {

    /** The same limit as a supplier's or customer's licence. */
    static final long MAX_BYTES = 5L * 1024 * 1024;

    private final CompanyRepository companies;
    private final LicenceRepository licences;
    private final FileStore files;
    private final AuditRecorder audit;
    private final Clock clock;

    OwnLicenceScanService(CompanyRepository companies, LicenceRepository licences, FileStore files, AuditRecorder audit,
            Clock clock) {
        this.companies = companies;
        this.licences = licences;
        this.files = files;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void upload(Licence.Kind kind, String fileName, byte[] bytes) {
        Licence licence = licence(kind);
        StoredFileInfo saved = files.put("OWN_LICENCE", fileName, bytes,
                Set.of(FileKind.PDF, FileKind.JPEG, FileKind.PNG), MAX_BYTES);
        licence.changeScan(saved.id(), TenantContext.userId().orElse(null), clock.instant());
        licences.saveAndFlush(licence);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LICENCE, licence.getCompanyId(),
                "Uploaded a licence scan").after(Map.of("kind", kind, "scanFileId", saved.id())));
    }

    @Transactional(readOnly = true)
    public StoredFileContent open(Licence.Kind kind) {
        UUID scan = licence(kind).getScanFileId();
        if (scan == null) {
            throw notFound("TENANCY_LICENCE_SCAN_NOT_FOUND", "No scan has been uploaded for this licence.");
        }
        return files.get(scan)
                .orElseThrow(() -> notFound("TENANCY_LICENCE_SCAN_NOT_FOUND", "This scan is no longer available."));
    }

    private Licence licence(Licence.Kind kind) {
        UUID tenantId = TenantContext.requireTenantId();
        return companies.findFirstByTenantIdAndPrimaryTrue(tenantId)
                .flatMap(c -> licences.findByTenantIdAndCompanyIdAndKindAndBranchIdIsNull(tenantId, c.getId(), kind))
                .orElseThrow(() -> notFound("TENANCY_LICENCE_NOT_FOUND", "Save the licence before adding its photo."));
    }

    private static MarunthagamException notFound(String code, String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, code, message);
    }
}
