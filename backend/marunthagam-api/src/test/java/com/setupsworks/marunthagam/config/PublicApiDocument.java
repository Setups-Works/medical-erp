package com.setupsworks.marunthagam.config;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.AntPathMatcher;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Cuts the full OpenAPI description down to the calls in {@code api_scope_endpoint}, for people outside Marunthagam. */
final class PublicApiDocument {

    private static final String TOKEN = "/api/v1/oauth/token";
    /** Feature and task numbers mean nothing outside. */
    private static final String INTERNAL = "\\s*\\((?:Hub |ADR-|[A-Z]{2,4}-\\d)[^)]*\\)";

    private PublicApiDocument() {
    }

    static String of(String full, JdbcTemplate jdbc) {
        JsonMapper json = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
        ObjectNode source = (ObjectNode) json.readTree(full);
        ObjectNode out = json.createObjectNode();
        out.put("openapi", source.path("openapi").asString());
        out.putObject("info").put("title", "Marunthagam API").put("version", "v1").put("description",
                "The calls an API key can make. Get a token with the key's ID and secret, then send it with each call.");
        ObjectNode paths = out.putObject("paths");
        ObjectNode token = (ObjectNode) source.path("paths").path(TOKEN).deepCopy();
        paths.set(TOKEN, token);

        AntPathMatcher matcher = new AntPathMatcher();
        for (Map<String, Object> row : jdbc.queryForList(
                "select e.scope_code, e.method, e.path, e.summary from api_scope_endpoint e join api_scope s on s.code = e.scope_code order by s.sort_order, e.sort_order")) {
            String method = row.get("method").toString().toLowerCase(java.util.Locale.ROOT);
            String pattern = row.get("path").toString();
            String path = source.path("paths").propertyNames().stream()
                    .filter(p -> pattern.equals(p.replaceAll("\\{[^}]+}", "*")) && matcher.match(pattern, p))
                    .filter(p -> source.path("paths").path(p).has(method)).findFirst()
                    .orElseThrow(() -> new IllegalStateException("No endpoint for " + method + " " + pattern));
            ObjectNode item = paths.has(path) ? (ObjectNode) paths.get(path) : paths.putObject(path);
            ObjectNode op = item.has(method) ? (ObjectNode) item.get(method)
                    : operation((ObjectNode) source.path("paths").path(path).path(method).deepCopy(), method, row.get("summary").toString());
            item.set(method, op);
            ((ArrayNode) op.get("security")).addObject().putArray("oauth2").add(row.get("scope_code").toString());
        }

        ObjectNode hooks = out.putObject("webhooks");
        for (Map<String, Object> e : jdbc.queryForList("select code, label, description from webhook_event_type order by sort_order")) {
            ObjectNode post = hooks.putObject(e.get("code").toString()).putObject("post");
            post.put("summary", e.get("label").toString()).put("description", e.get("description").toString());
            post.putObject("requestBody").putObject("content").putObject("application/json").putObject("schema").put("$ref", "#/components/schemas/WebhookEvent");
            post.putObject("responses").putObject("2XX").put("description", "Received");
        }

        ObjectNode components = out.putObject("components");
        ObjectNode schemas = components.putObject("schemas");
        ObjectNode event = schemas.putObject("WebhookEvent").put("type", "object").putObject("properties");
        event.putObject("id").put("type", "string").put("format", "uuid").put("description", "The same on every try; use it to skip repeats.");
        event.putObject("type").put("type", "string");
        event.putObject("occurredAt").put("type", "string").put("format", "date-time");
        event.putObject("recordId").put("type", "string").put("format", "uuid");
        event.putObject("path").put("type", "string").put("description", "Read the record here with an API key.");

        ObjectNode problem = schemas.putObject("Problem").put("type", "object").putObject("properties");
        problem.putObject("status").put("type", "integer");
        problem.putObject("code").put("type", "string").put("description", "Stable; decide by this, not by the text.");
        problem.putObject("title").put("type", "string");
        problem.putObject("detail").put("type", "string");
        problem.putObject("requestId").put("type", "string").put("description", "Give this to Marunthagam support.");
        ObjectNode errors = problem.putObject("errors").put("type", "array").putObject("items").put("type", "object").putObject("properties");
        errors.putObject("field").put("type", "string");
        errors.putObject("code").put("type", "string");
        errors.putObject("message").put("type", "string");

        Deque<JsonNode> open = new ArrayDeque<>();
        open.add(paths);
        while (!open.isEmpty()) {
            JsonNode node = open.pop();
            JsonNode ref = node.get("$ref");
            if (ref != null && ref.isString() && ref.asString().startsWith("#/components/schemas/")) {
                String name = ref.asString().substring("#/components/schemas/".length());
                if (!schemas.has(name)) {
                    JsonNode schema = source.path("components").path("schemas").path(name).deepCopy();
                    schemas.set(name, schema);
                    open.push(schema);
                }
            }
            node.values().forEach(open::push);
        }

        ObjectNode flow = components.putObject("securitySchemes").putObject("oauth2").put("type", "oauth2").putObject("flows")
                .putObject("clientCredentials").put("tokenUrl", TOKEN);
        ObjectNode scopes = flow.putObject("scopes");
        jdbc.query("select code, label from api_scope order by sort_order", rs -> {
            scopes.put(rs.getString(1), rs.getString(2));
        });
        clean(out);
        return json.writeValueAsString(out);
    }

    private static ObjectNode operation(ObjectNode op, String method, String summary) {
        op.remove("description");
        op.remove("tags");
        op.put("summary", summary);
        op.putArray("security");
        if (!"get".equals(method)) {
            ArrayNode parameters = op.has("parameters") ? (ArrayNode) op.get("parameters") : op.putArray("parameters");
            boolean named = parameters.valueStream().anyMatch(p -> "Idempotency-Key".equalsIgnoreCase(p.path("name").asString()));
            if (!named) {
                ObjectNode p = parameters.addObject().put("name", "Idempotency-Key").put("in", "header").put("required", false)
                        .put("description", "Send a new UUID for each write. Repeating the call with the same one gives the first answer again.");
                p.putObject("schema").put("type", "string").put("minLength", 8).put("maxLength", 100);
            }
        }
        ObjectNode responses = (ObjectNode) op.get("responses");
        for (String code : java.util.List.copyOf(responses.propertyNames())) {
            ObjectNode response = (ObjectNode) responses.get(code);
            if (!code.startsWith("2")) {
                // springdoc repeats the success shape on errors; every error is a Problem.
                response.putObject("content").putObject("application/problem+json").putObject("schema").put("$ref", "#/components/schemas/Problem");
            } else if (response.path("content") instanceof ObjectNode content && content.has("*/*")) {
                content.set("application/json", content.remove("*/*"));
            }
        }
        return op;
    }

    private static void clean(JsonNode node) {
        if (node instanceof ObjectNode o) {
            JsonNode text = o.get("description");
            if (text != null && text.isString()) {
                o.put("description", text.asString().replaceAll(INTERNAL, ""));
            }
        }
        node.values().forEach(PublicApiDocument::clean);
    }
}
