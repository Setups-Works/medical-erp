package com.setupsworks.marunthagam.modules.integrations.drugdb;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import tools.jackson.databind.JsonNode;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * DrugDB (drugdb.in) behind {@link MedicineReference}: {@code GET /v1/search?q=} and {@code GET /v1/products/{id}}.
 * One reused HTTP client, 5 s timeout. Search is never cached; a product is cached for an hour and revalidated with
 * its ETag. 429 → RATE_LIMITED (with Retry-After), 403 (plan ended) / 5xx / timeout → UNAVAILABLE, 404 → NOT_FOUND.
 * The reply is read as a tree so a new provider field never breaks the form.
 */
class DrugDbAdapter implements MedicineReference {

    private static final Logger log = LoggerFactory.getLogger(DrugDbAdapter.class);

    private record CachedProduct(Product product, String etag, Instant expiresAt) {
    }

    private final RestClient http;
    private final Clock clock;
    private final MedicineProviderProperties properties;
    private final Map<String, CachedProduct> products = new ConcurrentHashMap<>();

    DrugDbAdapter(MedicineProviderProperties properties, Clock clock, RestClient.Builder base) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
        factory.setReadTimeout(properties.timeout());
        RestClient.Builder builder = base.clone().baseUrl(properties.baseUrl()).requestFactory(factory);
        if (properties.apiKey() != null && !properties.apiKey().isBlank()) {
            builder.defaultHeader("X-Api-Key", properties.apiKey());
        }
        this.http = builder.build();
        this.clock = clock;
        this.properties = properties;
    }

    @Override
    public String source() {
        return "drugdb";
    }

    @Override
    public SearchResult search(String query, int limit) {
        JsonNode root = fetch(http.get().uri(u -> u.path("/v1/search").queryParam("q", query).queryParam("limit", limit)
                .build()), null).getBody();
        if (root == null || !root.has("results")) {
            throw new MedicineLookupException(Failure.UNAVAILABLE, "Provider answer unreadable");
        }
        List<Hit> hits = new ArrayList<>();
        for (JsonNode r : root.get("results")) {
            String id = text(r, "product_id");
            if (id != null) {
                hits.add(new Hit(id, text(r, "name"), text(r, "composition"), text(r, "dosage_form"),
                        text(r, "manufacturer"), text(r, "packaging"), decimal(r, "mrp")));
            }
        }
        List<String> ignored = new ArrayList<>();
        JsonNode ig = root.get("ignored");
        if (ig != null && ig.isArray()) {
            ig.forEach(n -> ignored.add(n.asText()));
        } else if (ig != null && ig.isTextual()) {
            ignored.add(ig.asText());
        }
        Notes notes = new Notes(root.path("fuzzy").asBoolean(false), text(root, "searched_as"),
                root.path("unit_ignored").asBoolean(false), List.copyOf(ignored));
        return new SearchResult(text(root, "query"), root.path("total").asInt(hits.size()), List.copyOf(hits), notes);
    }

    @Override
    public Product product(String productId) {
        Instant now = clock.instant();
        CachedProduct cached = products.get(productId);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.product();
        }
        ResponseEntity<JsonNode> response;
        try {
            response = fetch(http.get().uri("/v1/products/{id}", productId), cached == null ? null : cached.etag());
        } catch (NotModified e) {
            // Still current: keep the copy for another hour.
            products.put(productId, new CachedProduct(cached.product(), cached.etag(), now.plus(properties.productCacheTtl())));
            return cached.product();
        }
        JsonNode d = response.getBody();
        if (d == null || text(d, "product_id") == null) {
            throw new MedicineLookupException(Failure.UNAVAILABLE, "Provider answer unreadable");
        }
        Product product = new Product(text(d, "product_id"), text(d, "name"), text(d, "composition"),
                text(d, "dosage_form"), text(d, "manufacturer"), text(d, "pack_type"), decimal(d, "quantity"),
                text(d, "packaging"), decimal(d, "mrp"), text(d, "status"), strings(d.get("primary_use")),
                text(d.path("details").path("fact_box"), "Therapeutic Class"), source(), now);
        if (products.size() >= properties.productCacheMax()) {
            products.clear(); // bounded; a hot product is simply fetched again
        }
        products.put(productId, new CachedProduct(product, response.getHeaders().getETag(),
                now.plus(properties.productCacheTtl())));
        return product;
    }

    private static final class NotModified extends RuntimeException {
        NotModified() {
            super(null, null, false, false);
        }
    }

    private ResponseEntity<JsonNode> fetch(RestClient.RequestHeadersSpec<?> spec, String etag) {
        try {
            if (etag != null) {
                spec = spec.header("If-None-Match", etag);
            }
            return spec.retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {
                throw failureFor(res.getStatusCode().value(), res.getHeaders().getFirst("Retry-After"));
            }).onStatus(s -> s.value() == 304, (req, res) -> {
                throw new NotModified();
            }).toEntity(JsonNode.class);
        } catch (MedicineLookupException | NotModified e) {
            throw e;
        } catch (ResourceAccessException e) {
            log.warn("DrugDB timed out or unreachable: {}", e.getMessage());
            throw new MedicineLookupException(Failure.UNAVAILABLE, "Provider unreachable");
        } catch (RestClientException e) {
            log.warn("DrugDB returned an unreadable answer: {}", e.getMessage());
            throw new MedicineLookupException(Failure.UNAVAILABLE, "Provider answer unreadable");
        }
    }

    private static MedicineLookupException failureFor(int status, String retryAfter) {
        return switch (status) {
            case 404 -> new MedicineLookupException(Failure.NOT_FOUND, "Unknown product");
            case 429 -> new MedicineLookupException(Failure.RATE_LIMITED, "Provider rate limit", seconds(retryAfter));
            default -> {
                // 400 (bad query), 401 / 403 (key missing or plan ended) and 5xx all mean "no reference now".
                log.warn("DrugDB answered HTTP {}", status);
                yield new MedicineLookupException(Failure.UNAVAILABLE, "Provider error " + status);
            }
        };
    }

    private static Integer seconds(String retryAfter) {
        try {
            return retryAfter == null ? null : Integer.valueOf(retryAfter.trim());
        } catch (NumberFormatException e) {
            return null; // an HTTP date: the caller falls back to its own default
        }
    }

    private static List<String> strings(JsonNode n) {
        List<String> out = new ArrayList<>();
        if (n != null && n.isArray()) {
            n.forEach(v -> {
                String s = v.asText().trim();
                if (!s.isEmpty()) {
                    out.add(s);
                }
            });
        }
        return List.copyOf(out);
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.get(field);
        if (v == null || v.isNull()) {
            return null;
        }
        String s = v.asText().trim();
        return s.isEmpty() ? null : s;
    }

    private static BigDecimal decimal(JsonNode n, String field) {
        String s = text(n, field);
        if (s == null) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
