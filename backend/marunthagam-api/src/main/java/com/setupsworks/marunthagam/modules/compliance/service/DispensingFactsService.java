package com.setupsworks.marunthagam.modules.compliance.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.RestrictedItem;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ScheduleRule;
import com.setupsworks.marunthagam.modules.catalog.api.DrugReference;
import com.setupsworks.marunthagam.modules.compliance.domain.AllergyFamily;
import com.setupsworks.marunthagam.modules.compliance.domain.Doctor;
import com.setupsworks.marunthagam.modules.compliance.domain.SafetyRules;
import com.setupsworks.marunthagam.modules.compliance.domain.SafetyRules.Medicine;
import com.setupsworks.marunthagam.modules.compliance.repository.AllergyFamilyRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.DoctorSpecifications;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;

import org.springframework.stereotype.Service;

/** {@link DispensingFacts} over the doctors, the schedule rules, the patient profile and the drug reference. */
@Service
class DispensingFactsService implements DispensingFacts {

    private final DoctorRepository doctors;
    private final CatalogFacade catalog;
    private final DrugReference reference;
    private final CustomerHealthService health;
    private final AllergyFamilyRepository families;

    DispensingFactsService(DoctorRepository doctors, CatalogFacade catalog, DrugReference reference, CustomerHealthService health,
            AllergyFamilyRepository families) {
        this.doctors = doctors;
        this.catalog = catalog;
        this.reference = reference;
        this.health = health;
        this.families = families;
    }

    @Override
    public Optional<String> healthConsentText() {
        return health.currentConsentText();
    }

    @Override
    public Optional<DoctorRef> doctor(UUID tenantId, UUID id) {
        return doctors.findByTenantIdAndId(tenantId, id).filter(d -> d.getDetails().active()).map(DispensingFactsService::ref);
    }

    @Override
    public List<DoctorRef> doctors(UUID tenantId, String q, int limit) {
        return doctors.findAll(DoctorSpecifications.matching(tenantId, q, true), Paging.at(0, limit)).stream()
                .map(DispensingFactsService::ref).toList();
    }

    private static DoctorRef ref(Doctor d) {
        return new DoctorRef(d.getId(), d.getDetails().name(), d.getDetails().regNo(), d.getDetails().clinic());
    }

    @Override
    public Set<UUID> needPrescription(Collection<UUID> itemIds) {
        return classified(itemIds, i -> Boolean.TRUE.equals(i.rxRequired()), r -> Boolean.TRUE.equals(r.rxRequired()));
    }

    @Override
    public Set<UUID> withHealthRecord(UUID tenantId) {
        return health.withRecord(tenantId);
    }

    @Override
    public Set<UUID> needPatientName(Collection<UUID> itemIds) {
        return classified(itemIds, i -> false, r -> Boolean.TRUE.equals(r.registerRequired()));
    }

    /** Only what the business recorded counts: an unrecorded rule never blocks a sale. */
    private Set<UUID> classified(Collection<UUID> itemIds, Predicate<RestrictedItem> item, Predicate<ScheduleRule> rule) {
        Set<String> codes = catalog.scheduleRules().stream().filter(rule).map(ScheduleRule::code).collect(Collectors.toSet());
        return catalog.classifiedItems(new LinkedHashSet<>(itemIds)).stream()
                .filter(i -> item.test(i) || i.scheduleCode() != null && codes.contains(i.scheduleCode()))
                .map(RestrictedItem::id).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Override
    public Safety safety(UUID tenantId, UUID partyId, Collection<UUID> itemIds, boolean cachedOnly) {
        List<DrugReference.Medicine> billed = reference.medicines(tenantId, new LinkedHashSet<>(itemIds));
        List<Medicine> medicines = billed.stream().map(m -> new Medicine(m.id(), m.name(), m.salts())).toList();
        Map<String, Warning> out = new LinkedHashMap<>();
        String note = partyId == null ? null : health.allergiesForDispensing(partyId).orElse(null);
        for (Medicine m : SafetyRules.allergic(note, medicines, note == null ? Map.of() : saltsOfFamily())) {
            put(out, WarningKind.ALLERGY, "", m.name() + " may match an allergy on this customer's record.", List.of(m));
        }
        SafetyRules.repeated(medicines).forEach((salt, same) -> put(out, WarningKind.DUPLICATE, salt,
                same.stream().map(Medicine::name).collect(Collectors.joining(" and ")) + " both contain " + salt + ".", same));
        if (medicines.size() < 2) {
            return new Safety(List.copyOf(out.values()), true);
        }
        Map<UUID, Medicine> byId = medicines.stream().collect(Collectors.toMap(Medicine::id, m -> m));
        DrugReference.Interactions known = reference.interactions(billed, cachedOnly);
        for (DrugReference.Interaction i : known.found()) {
            List<Medicine> pair = Stream.of(i.itemId(), i.otherItemId()).sorted().map(byId::get).toList();
            put(out, WarningKind.INTERACTION, "", pair.get(0).name() + " and " + pair.get(1).name()
                    + ": the drug reference lists an interaction (" + i.salt() + ", " + i.otherSalt() + ").", pair);
        }
        return new Safety(new ArrayList<>(out.values()), known.complete());
    }

    private Map<String, Set<String>> saltsOfFamily() {
        return families.findAll().stream().collect(Collectors.groupingBy(AllergyFamily::getFamily,
                Collectors.mapping(AllergyFamily::getSalt, Collectors.toSet())));
    }

    private static void put(Map<String, Warning> out, WarningKind kind, String about, String message, List<Medicine> of) {
        String key = Stream.concat(Stream.of(kind.name(), about).filter(s -> !s.isEmpty()),
                of.stream().map(m -> m.id().toString()).sorted().limit(2)).collect(Collectors.joining(":"));
        out.putIfAbsent(key, new Warning(key, kind, message, of.stream().map(Medicine::id).toList(),
                of.stream().map(Medicine::name).toList()));
    }
}
