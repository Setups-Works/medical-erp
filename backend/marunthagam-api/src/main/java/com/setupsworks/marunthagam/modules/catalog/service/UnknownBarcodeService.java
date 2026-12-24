package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.UnknownBarcode;
import com.setupsworks.marunthagam.modules.catalog.repository.DrugReferenceQueries;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.MedicineLookupException;

import org.springframework.stereotype.Service;

/** CAT-22. Only the barcode goes to the provider. */
@Service
class UnknownBarcodeService implements UnknownBarcode {

    private static final int SUGGESTIONS = 5;

    private final DrugReferenceQueries queries;
    private final MedicineReference reference;

    UnknownBarcodeService(DrugReferenceQueries queries, MedicineReference reference) {
        this.queries = queries;
        this.reference = reference;
    }

    @Override
    public Found lookUp(UUID tenantId, String code) {
        var own = queries.inactiveByBarcode(tenantId, code).orElse(null);
        if (own != null) {
            return new Found(own.id(), own.name(), List.of(), true);
        }
        try {
            MedicineReference.SearchResult r = reference.search(code, SUGGESTIONS);
            // A guessed match for a barcode is another product: only an exact answer is offered.
            List<Suggestion> hits = r.notes().fuzzy() || r.notes().unitIgnored() || !r.notes().ignored().isEmpty() ? List.of()
                    : r.hits().stream().map(h -> new Suggestion(h.productId(), h.name(), h.composition(),
                            h.manufacturer(), h.packaging())).toList();
            return new Found(null, null, hits, true);
        } catch (MedicineLookupException e) {
            return new Found(null, null, List.of(), false);
        }
    }
}
