package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ReferenceProductResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ReferenceSearchResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.MedicineReferenceMapper;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.MedicineLookupException;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Search-as-you-type on Add medicine (CAT-24). Only the typed text or a product id goes to the provider, never
 * tenant data. Nothing is saved here: the form pre-fills, the pharmacist confirms, and only then is a medicine
 * added (with its source). A provider that is down, over its limit or not configured is "reference unavailable":
 * the form keeps working by hand.
 */
@Service
public class MedicineReferenceService {

    private static final Logger log = LoggerFactory.getLogger(MedicineReferenceService.class);

    public static final int QUERY_MIN = 2;
    public static final int QUERY_MAX = 80;
    public static final int LIMIT_DEFAULT = 8;
    public static final int LIMIT_MAX = 20;
    /** The provider's own id shape (DrugDB: DDID…, the bundled list: SEED…), checked before it is used. */
    public static final Pattern PRODUCT_ID = Pattern.compile("^(DDID|SEED)[A-Z0-9]{4,20}$");

    private record Window(long startMillis, int count) {
    }

    private final MedicineReference reference;
    private final MedicineReferenceProperties properties;
    private final MedicineReferenceMapper mapper;
    private final Clock clock;
    private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

    MedicineReferenceService(MedicineReference reference, MedicineReferenceProperties properties,
            MedicineReferenceMapper mapper, Clock clock) {
        this.reference = reference;
        this.properties = properties;
        this.mapper = mapper;
        this.clock = clock;
    }

    public ReferenceSearchResponse search(String rawQuery, Integer rawLimit) {
        String query = rawQuery == null ? "" : rawQuery.trim().replaceAll("\\s+", " ");
        if (query.length() < QUERY_MIN || query.length() > QUERY_MAX || ItemFieldRulesHolder.hasControl(query)) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_REFERENCE_QUERY_INVALID",
                    "Type " + QUERY_MIN + " to " + QUERY_MAX + " letters or digits to search.");
        }
        int limit = rawLimit == null ? LIMIT_DEFAULT : Math.max(1, Math.min(LIMIT_MAX, rawLimit));
        return mapper.toResponse(call(() -> reference.search(query, limit), "search"), reference.source());
    }

    public ReferenceProductResponse product(String productId) {
        if (productId == null || !PRODUCT_ID.matcher(productId).matches()) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_REFERENCE_ID_INVALID",
                    "That isn't a medicine reference id.");
        }
        return mapper.toResponse(call(() -> reference.product(productId), "product"));
    }

    private <T> T call(java.util.function.Supplier<T> lookup, String what) {
        UUID tenantId = TenantContext.requireTenantId();
        countLookup(tenantId);
        try {
            T result = lookup.get();
            log.info("Medicine reference {} tenant={} source={} result=OK", what, tenantId, reference.source());
            return result;
        } catch (MedicineLookupException e) {
            log.info("Medicine reference {} tenant={} source={} result={}", what, tenantId, reference.source(),
                    e.failure());
            throw switch (e.failure()) {
                case NOT_FOUND -> new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_REFERENCE_NOT_FOUND",
                        "The medicine reference doesn't know this product.");
                case RATE_LIMITED -> rateLimited(e.retryAfterSeconds());
                case UNAVAILABLE -> new MarunthagamException(ErrorKind.UNAVAILABLE,
                        "CATALOG_REFERENCE_UNAVAILABLE", "Medicine reference isn't available now. Enter the details by hand.");
            };
        }
    }

    private void countLookup(UUID tenantId) {
        long now = clock.millis();
        Window w = windows.compute(tenantId, (k, cur) -> cur == null || now - cur.startMillis() >= 60_000
                ? new Window(now, 1) : new Window(cur.startMillis(), cur.count() + 1));
        if (w.count() > properties.lookupsPerMinutePerTenant()) {
            throw rateLimited(null);
        }
    }

    private static MarunthagamException rateLimited(Integer retryAfterSeconds) {
        MarunthagamException e = new MarunthagamException(ErrorKind.TOO_MANY_REQUESTS, "CATALOG_REFERENCE_RATE_LIMITED",
                "Too many searches. Try again in a minute.");
        if (retryAfterSeconds != null) {
            e.setProperty("retryAfterSeconds", retryAfterSeconds);
        }
        return e;
    }

    /** Control characters never belong in a search (same rule as the item text fields). */
    private static final class ItemFieldRulesHolder {
        static boolean hasControl(String s) {
            return s.chars().anyMatch(Character::isISOControl);
        }
    }
}
