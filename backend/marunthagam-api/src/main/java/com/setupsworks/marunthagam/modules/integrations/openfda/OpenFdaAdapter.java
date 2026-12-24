package com.setupsworks.marunthagam.modules.integrations.openfda;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * openFDA drug labels behind {@link DrugLabelReference}: {@code GET /drug/label.json?search=…&limit=…}. One reused
 * HTTP client, 5 s timeout, optional {@code api_key}. A label is cached by its {@code set_id} for a week (the provider
 * updates weekly); searching also fills that cache but is itself never cached. 404 ("No matches found!") is an empty
 * search or NOT_FOUND, 429 → RATE_LIMITED with Retry-After, everything else → UNAVAILABLE. The reply is read as a tree
 * so a new provider field never breaks a screen.
 */
class OpenFdaAdapter implements DrugLabelReference {

    private static final Logger log = LoggerFactory.getLogger(OpenFdaAdapter.class);
    /** Longest leaflet section kept: the pharmacist reads the start, the rest stays with the provider. */
    private static final int MAX_TEXT = 2000;

    private record Cached(Label label, Instant expiresAt) {
    }

    private final RestClient http;
    private final Clock clock;
    private final OpenFdaProperties properties;
    private final Map<String, Cached> labels = new ConcurrentHashMap<>();

    OpenFdaAdapter(OpenFdaProperties properties, Clock clock, RestClient.Builder base) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(properties.timeout()).build());
        factory.setReadTimeout(properties.timeout());
        this.http = base.clone().baseUrl(properties.baseUrl()).requestFactory(factory).build();
        this.clock = clock;
        this.properties = properties;
    }

    @Override
    public String source() {
        return "openfda";
    }

    @Override
    public List<Label> search(String name, int limit) {
        String term = clean(name);
        if (term.isEmpty()) {
            return List.of();
        }
        String query = "openfda.brand_name:\"" + term + "\" OR openfda.generic_name:\"" + term + "\"";
        JsonNode root;
        try {
            root = get(query, Math.max(1, Math.min(limit, properties.maxResults())));
        } catch (LabelLookupException e) {
            if (e.failure() == Failure.NOT_FOUND) {
                return List.of(); // "No matches found!" is a normal answer to a search
            }
            throw e;
        }
        List<Label> out = new ArrayList<>();
        Instant now = clock.instant();
        for (JsonNode r : root.path("results")) {
            Label label = toLabel(r, now);
            if (label != null) {
                remember(label, now);
                out.add(label);
            }
        }
        return List.copyOf(out);
    }

    @Override
    public Label label(String setId) {
        String id = clean(setId);
        Instant now = clock.instant();
        Cached cached = labels.get(id);
        if (cached != null && cached.expiresAt().isAfter(now)) {
            return cached.label();
        }
        JsonNode root = get("set_id:\"" + id + "\"", 1);
        for (JsonNode r : root.path("results")) {
            Label label = toLabel(r, now);
            if (label != null) {
                remember(label, now);
                return label;
            }
        }
        throw new LabelLookupException(Failure.NOT_FOUND, "Unknown label");
    }

    private void remember(Label label, Instant now) {
        if (labels.size() >= properties.labelCacheMax()) {
            labels.clear(); // bounded; a hot label is simply fetched again
        }
        labels.put(label.setId(), new Cached(label, now.plus(properties.labelCacheTtl())));
    }

    private JsonNode get(String search, int limit) {
        try {
            JsonNode body = http.get().uri(u -> {
                u.path("/drug/label.json").queryParam("search", "{s}").queryParam("limit", limit);
                if (properties.apiKey() != null && !properties.apiKey().isBlank()) {
                    u.queryParam("api_key", "{k}");
                    return u.build(search, properties.apiKey());
                }
                return u.build(search);
            }).retrieve().onStatus(HttpStatusCode::isError, (req, res) -> {
                throw failureFor(res.getStatusCode().value(), res.getHeaders().getFirst("Retry-After"));
            }).body(JsonNode.class);
            if (body == null || !body.has("results")) {
                throw new LabelLookupException(Failure.UNAVAILABLE, "Provider answer unreadable");
            }
            return body;
        } catch (LabelLookupException e) {
            throw e;
        } catch (ResourceAccessException e) {
            log.warn("openFDA timed out or unreachable: {}", e.getMessage());
            throw new LabelLookupException(Failure.UNAVAILABLE, "Provider unreachable");
        } catch (RestClientException e) {
            log.warn("openFDA returned an unreadable answer: {}", e.getMessage());
            throw new LabelLookupException(Failure.UNAVAILABLE, "Provider answer unreadable");
        }
    }

    private static LabelLookupException failureFor(int status, String retryAfter) {
        return switch (status) {
            case 404 -> new LabelLookupException(Failure.NOT_FOUND, "No matches");
            case 429 -> new LabelLookupException(Failure.RATE_LIMITED, "Provider rate limit", seconds(retryAfter));
            default -> {
                log.warn("openFDA answered HTTP {}", status);
                yield new LabelLookupException(Failure.UNAVAILABLE, "Provider error " + status);
            }
        };
    }

    private Label toLabel(JsonNode r, Instant now) {
        String setId = text(r, "set_id");
        if (setId == null) {
            return null;
        }
        JsonNode f = r.path("openfda");
        List<String> manufacturers = strings(f.get("manufacturer_name"));
        return new Label(setId, strings(f.get("brand_name")), strings(f.get("generic_name")),
                manufacturers.isEmpty() ? null : manufacturers.get(0), strings(f.get("route")),
                first(r, "purpose"), first(r, "indications_and_usage"), firstOf(r, "warnings", "warnings_and_cautions"),
                text(r, "effective_time"), source(), now,
                new Leaflet(first(r, "boxed_warning"), first(r, "dosage_and_administration"),
                        first(r, "contraindications"), first(r, "drug_interactions"),
                        firstOf(r, "pregnancy", "pregnancy_or_breast_feeding"),
                        firstOf(r, "storage_and_handling", "how_supplied")));
    }

    /** Leaflet sections arrive as arrays of paragraphs; keep the first, cut to a readable length. */
    private static String first(JsonNode r, String field) {
        List<String> parts = strings(r.get(field));
        if (parts.isEmpty()) {
            return null;
        }
        String s = parts.get(0);
        return s.length() > MAX_TEXT ? s.substring(0, MAX_TEXT) : s;
    }

    private static String firstOf(JsonNode r, String field, String other) {
        String s = first(r, field);
        return s == null ? first(r, other) : s;
    }

    /** What is sent to the provider: letters, digits, spaces and a few name characters; no quotes or control chars. */
    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("[^\\p{L}\\p{N} .,'+/()-]", " ").replaceAll("\\s+", " ").trim();
    }

    private static Integer seconds(String retryAfter) {
        try {
            return retryAfter == null ? null : Integer.valueOf(retryAfter.trim());
        } catch (NumberFormatException e) {
            return null;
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
        } else if (n != null && n.isTextual() && !n.asText().isBlank()) {
            out.add(n.asText().trim());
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
}
