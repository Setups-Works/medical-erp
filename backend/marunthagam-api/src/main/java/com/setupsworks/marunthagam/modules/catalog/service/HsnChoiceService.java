package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.repository.HsnReferenceStore;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The HSN dropdown of the medicine form: common pharmacy codes, plus the codes this business gave a GST rate. */
@Service
public class HsnChoiceService {

    /** {@code description} is null for a code of the business's own; {@code rate} is null when it has no GST today. */
    public record HsnChoice(String code, String description, String rate, String cess) {
    }

    public record HsnChoices(List<HsnChoice> items) {
    }

    private final HsnReferenceStore reference;
    private final TaxRateDirectory taxRates;
    private final ItemProfileService profiles;
    private final PermissionChecker permissions;

    HsnChoiceService(HsnReferenceStore reference, TaxRateDirectory taxRates, ItemProfileService profiles,
            PermissionChecker permissions) {
        this.reference = reference;
        this.taxRates = taxRates;
        this.profiles = profiles;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public HsnChoices choices() {
        permissions.require(ItemEditService.MANAGE);
        Map<String, HsnChoice> out = new LinkedHashMap<>();
        reference.all().forEach(r -> out.put(r.code(), new HsnChoice(r.code(), r.description(), null, null)));
        taxRates.mapped(profiles.today()).forEach(m -> {
            HsnChoice known = out.get(m.hsn());
            out.put(m.hsn(), new HsnChoice(m.hsn(), known == null ? null : known.description(),
                    m.rate().rate().toPlainString(), m.rate().cess().toPlainString()));
        });
        return new HsnChoices(List.copyOf(out.values()));
    }
}
