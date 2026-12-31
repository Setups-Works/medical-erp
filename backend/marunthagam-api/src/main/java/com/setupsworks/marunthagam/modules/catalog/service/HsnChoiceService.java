package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.dto.response.HsnChoicesResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.HsnChoicesResponse.Choice;
import com.setupsworks.marunthagam.modules.catalog.dto.response.HsnTaxResponse;
import com.setupsworks.marunthagam.modules.catalog.repository.HsnReferenceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The HSN codes of the medicine form: common pharmacy codes plus the ones this business gave a GST rate, and the GST a
 * code carries today. Read only; the controller checks the permission.
 */
@Service
public class HsnChoiceService {

    private final HsnReferenceRepository reference;
    private final TaxRateDirectory taxRates;
    private final ItemProfileService profiles;

    HsnChoiceService(HsnReferenceRepository reference, TaxRateDirectory taxRates, ItemProfileService profiles) {
        this.reference = reference;
        this.taxRates = taxRates;
        this.profiles = profiles;
    }

    @Transactional(readOnly = true)
    public HsnChoicesResponse choices() {
        Map<String, Choice> out = new LinkedHashMap<>();
        reference.findInOrder().forEach(r -> out.put(r.getCode(),
                new Choice(r.getCode(), r.getDescription(), null, null)));
        taxRates.mapped(profiles.today()).forEach(m -> {
            Choice known = out.get(m.hsn());
            out.put(m.hsn(), new Choice(m.hsn(), known == null ? null : known.description(),
                    m.rate().rate().toPlainString(), m.rate().cess().toPlainString()));
        });
        return new HsnChoicesResponse(List.copyOf(out.values()));
    }

    /** The GST an HSN carries today, so the form shows it instead of asking for it. */
    @Transactional(readOnly = true)
    public HsnTaxResponse tax(String hsn) {
        return taxRates.forHsn(hsn, profiles.today())
                .map(r -> new HsnTaxResponse(hsn, true, r.id(), r.rate().toPlainString(), r.cess().toPlainString(),
                        r.validFrom()))
                .orElse(new HsnTaxResponse(hsn, false, null, null, null, null));
    }
}
