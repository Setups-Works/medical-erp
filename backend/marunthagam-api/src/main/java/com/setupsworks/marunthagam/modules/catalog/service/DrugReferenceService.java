package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.DrugReference;
import com.setupsworks.marunthagam.modules.catalog.domain.SaltNames;
import com.setupsworks.marunthagam.modules.catalog.repository.DrugReferenceQueries;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.Label;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.LabelLookupException;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The drug reference panel (CAT-21): US labels by salt, for a pharmacist to read. Never fills a field and never decides a
 * sale. Only a salt name leaves Marunthagam. A provider that is off or down gives "not available", never an error.
 */
@Service
public class DrugReferenceService implements DrugReference {

    public static final String VIEW = "catalog.item.view";
    private static final int LABELS_PER_SALT = 10;
    private static final Duration KEPT = Duration.ofDays(7);
    private static final Duration MISS_KEPT = Duration.ofHours(6);
    private static final int CACHE_MAX = 1000;

    /** {@code label} null: the source knows no label for the salt. */
    private record Cached(Label label, Instant until) {
    }

    public record DrugLeaflet(String setId, List<String> genericNames, String indications, String dosage,
            String boxedWarning, String warnings, String contraindications, String interactions, String pregnancy,
            String storage, String effectiveDate) {
    }

    /** {@code usName} is the name searched; {@code leaflet} null when the source has none or did not answer. */
    public record DrugSalt(String salt, String usName, DrugLeaflet leaflet) {
    }

    public record DrugReferencePanel(boolean available, String source, List<DrugSalt> salts) {
    }

    private final DrugReferenceQueries queries;
    private final DrugLabelReference labels;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final Map<String, Cached> bySalt = new ConcurrentHashMap<>();

    DrugReferenceService(DrugReferenceQueries queries, DrugLabelReference labels, PermissionChecker permissions,
            Clock clock) {
        this.queries = queries;
        this.labels = labels;
        this.permissions = permissions;
        this.clock = clock;
    }

    /** Not transactional: the provider is slow and must not hold a database connection. */
    public DrugReferencePanel panel(UUID itemId) {
        permissions.require(VIEW);
        List<Medicine> found = medicines(TenantContext.requireTenantId(), List.of(itemId));
        if (found.isEmpty()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
        }
        List<String> salts = found.get(0).salts();
        Map<String, String> us = queries.usNames(salts);
        boolean answered = false;
        List<DrugSalt> out = new ArrayList<>();
        for (String salt : salts) {
            String name = us.getOrDefault(salt, salt);
            Optional<Cached> hit = label(name, false);
            answered |= hit.isPresent();
            out.add(new DrugSalt(salt, name, hit.map(Cached::label).map(DrugReferenceService::leaflet).orElse(null)));
        }
        return new DrugReferencePanel(answered, labels.source(), out);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Medicine> medicines(UUID tenantId, Collection<UUID> itemIds) {
        return queries.compositions(tenantId, itemIds).stream()
                .map(c -> new Medicine(c.id(), c.name(), SaltNames.of(c.text()))).toList();
    }

    @Override
    public Interactions interactions(List<Medicine> medicines, boolean cachedOnly) {
        Map<String, String> us = queries.usNames(medicines.stream().flatMap(m -> m.salts().stream()).distinct().toList());
        List<Interaction> found = new ArrayList<>();
        boolean complete = true;
        for (Medicine m : medicines) {
            for (String salt : m.salts()) {
                Optional<Cached> hit = label(us.getOrDefault(salt, salt), cachedOnly);
                complete &= hit.isPresent();
                String text = hit.map(Cached::label).map(Label::leaflet).map(DrugLabelReference.Leaflet::interactions)
                        .orElse(null);
                if (text == null) {
                    continue;
                }
                String lower = text.toLowerCase(Locale.ROOT);
                for (Medicine other : medicines) {
                    if (other.id().equals(m.id())) {
                        continue;
                    }
                    for (String otherSalt : other.salts()) {
                        if (!otherSalt.equals(salt) && (names(lower, otherSalt) || names(lower, us.getOrDefault(otherSalt, otherSalt)))) {
                            found.add(new Interaction(m.id(), other.id(), salt, otherSalt));
                        }
                    }
                }
            }
        }
        return new Interactions(List.copyOf(found), complete);
    }

    @Override
    public List<SaltPair> cachedInteractions(Collection<String> salts) {
        List<String> all = salts.stream().distinct().sorted().toList();
        Map<String, String> us = queries.usNames(all);
        List<SaltPair> found = new ArrayList<>();
        for (String salt : all) {
            String text = label(us.getOrDefault(salt, salt), true).map(Cached::label).map(Label::leaflet)
                    .map(DrugLabelReference.Leaflet::interactions).orElse(null);
            if (text == null) {
                continue;
            }
            String lower = text.toLowerCase(Locale.ROOT);
            all.stream().filter(o -> !o.equals(salt) && (names(lower, o) || names(lower, us.getOrDefault(o, o))))
                    .forEach(o -> found.add(new SaltPair(salt, o)));
        }
        return found;
    }

    private static boolean names(String text, String salt) {
        return java.util.regex.Pattern.compile("(^|[^a-z])" + java.util.regex.Pattern.quote(salt) + "([^a-z]|$)")
                .matcher(text).find();
    }

    /** Empty: not answered (off, down, rate limited, or not fetched yet while {@code cachedOnly}). */
    private Optional<Cached> label(String usName, boolean cachedOnly) {
        Instant now = clock.instant();
        Cached kept = bySalt.get(usName);
        if (kept != null && kept.until().isAfter(now)) {
            return Optional.of(kept);
        }
        if (cachedOnly) {
            return Optional.empty();
        }
        try {
            Label best = best(labels.search(usName, LABELS_PER_SALT), usName);
            Cached fresh = new Cached(best, now.plus(best == null ? MISS_KEPT : KEPT));
            if (bySalt.size() >= CACHE_MAX) {
                bySalt.clear(); // bounded; a common salt is simply fetched again
            }
            bySalt.put(usName, fresh);
            return Optional.of(fresh);
        } catch (LabelLookupException e) {
            return Optional.empty();
        }
    }

    /** The label of the salt alone before one of a combination; a label that only matches by brand is not used. */
    private static Label best(List<Label> found, String usName) {
        return found.stream().filter(l -> l.genericNames().stream().anyMatch(g -> names(g.toLowerCase(Locale.ROOT), usName)))
                .min(java.util.Comparator.comparingInt((Label l) -> l.genericNames().stream()
                        .mapToInt(g -> SaltNames.of(g.replaceAll("(?i),|\\band\\b", "+")).size()).min().orElse(Integer.MAX_VALUE)))
                .orElse(null);
    }

    private static DrugLeaflet leaflet(Label l) {
        DrugLabelReference.Leaflet x = l.leaflet();
        return new DrugLeaflet(l.setId(), l.genericNames(), l.indications(), x.dosage(), x.boxedWarning(), l.warnings(),
                x.contraindications(), x.interactions(), x.pregnancy(), x.storage(), l.effectiveDate());
    }
}
