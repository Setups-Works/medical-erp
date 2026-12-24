package com.setupsworks.marunthagam.modules.auth.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.auth.service.ScimService;

import io.swagger.v3.oas.annotations.Hidden;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;

/** PLT-34: the SCIM 2.0 endpoint a customer's directory calls (RFC 7643 / 7644, Users only). Not part of the app's own API. */
@Hidden
@RestController
@RequestMapping(path = "/scim/v2", produces = { "application/scim+json", "application/json" })
class ScimController {

    private static final String USER = "urn:ietf:params:scim:schemas:core:2.0:User";

    private final ScimService scim;

    ScimController(ScimService scim) {
        this.scim = scim;
    }

    @GetMapping("/ServiceProviderConfig")
    ResponseEntity<Object> config(@RequestHeader(value = "Authorization", required = false) String auth) {
        return answer(() -> scim.withToken(auth, t -> ResponseEntity.ok(Map.of("schemas", List.of("urn:ietf:params:scim:schemas:core:2.0:ServiceProviderConfig"),
                "patch", Map.of("supported", true), "bulk", Map.of("supported", false, "maxOperations", 0, "maxPayloadSize", 0), "filter", Map.of("supported", true, "maxResults", 200),
                "changePassword", Map.of("supported", false), "sort", Map.of("supported", false), "etag", Map.of("supported", false),
                "authenticationSchemes", List.of(Map.of("type", "oauthbearertoken", "name", "Bearer token", "description", "Token created under Single sign-on"))))));
    }

    @GetMapping("/Users")
    ResponseEntity<Object> list(@RequestHeader(value = "Authorization", required = false) String auth, @RequestParam(required = false) String filter,
            @RequestParam(defaultValue = "1") int startIndex, @RequestParam(defaultValue = "100") int count) {
        return answer(() -> scim.withToken(auth, t -> {
            var page = scim.list(filter, startIndex, count);
            return ResponseEntity.ok(Map.of("schemas", List.of("urn:ietf:params:scim:api:messages:2.0:ListResponse"), "totalResults", page.total(), "startIndex", page.startIndex(),
                    "itemsPerPage", page.items().size(), "Resources", page.items().stream().map(ScimController::resource).toList()));
        }));
    }

    @GetMapping("/Users/{id}")
    ResponseEntity<Object> get(@RequestHeader(value = "Authorization", required = false) String auth, @PathVariable UUID id) {
        return answer(() -> scim.withToken(auth, t -> ResponseEntity.ok(resource(scim.get(id)))));
    }

    @PostMapping("/Users")
    ResponseEntity<Object> create(@RequestHeader(value = "Authorization", required = false) String auth, @RequestBody JsonNode body) {
        return answer(() -> scim.withToken(auth, t -> ResponseEntity.status(HttpStatus.CREATED).body(resource(scim.create(t, incoming(body))))));
    }

    @PutMapping("/Users/{id}")
    ResponseEntity<Object> replace(@RequestHeader(value = "Authorization", required = false) String auth, @PathVariable UUID id, @RequestBody JsonNode body) {
        return answer(() -> scim.withToken(auth, t -> ResponseEntity.ok(resource(scim.update(t, id, incoming(body))))));
    }

    @PatchMapping("/Users/{id}")
    ResponseEntity<Object> patch(@RequestHeader(value = "Authorization", required = false) String auth, @PathVariable UUID id, @RequestBody JsonNode body) {
        return answer(() -> scim.withToken(auth, t -> ResponseEntity.ok(resource(scim.update(t, id, patched(body))))));
    }

    @DeleteMapping("/Users/{id}")
    ResponseEntity<Object> delete(@RequestHeader(value = "Authorization", required = false) String auth, @PathVariable UUID id) {
        return answer(() -> scim.withToken(auth, t -> {
            scim.delete(id);
            return ResponseEntity.noContent().build();
        }));
    }

    /** Errors in the shape SCIM clients read. */
    private static ResponseEntity<Object> answer(Supplier<ResponseEntity<?>> work) {
        try {
            var done = work.get();
            return ResponseEntity.status(done.getStatusCode()).body(done.getBody());
        } catch (MarunthagamException e) {
            return ResponseEntity.status(e.status()).body(Map.of("schemas", List.of("urn:ietf:params:scim:api:messages:2.0:Error"), "status", String.valueOf(e.status().value()),
                    "detail", e.getMessage()));
        }
    }

    private static Map<String, Object> resource(ScimService.Person p) {
        var out = new java.util.LinkedHashMap<String, Object>();
        out.put("schemas", List.of(USER));
        out.put("id", p.id().toString());
        out.put("userName", p.userName());
        out.put("displayName", p.displayName());
        out.put("name", Map.of("formatted", p.displayName()));
        out.put("emails", List.of(Map.of("value", p.userName(), "primary", true)));
        out.put("active", p.active());
        if (p.externalId() != null) {
            out.put("externalId", p.externalId());
        }
        out.put("meta", Map.of("resourceType", "User"));
        return out;
    }

    private static ScimService.Incoming incoming(JsonNode body) {
        String name = text(body.path("displayName"));
        if (name == null) {
            name = text(body.path("name").path("formatted"));
        }
        if (name == null) {
            String joined = (body.path("name").path("givenName").asString("") + " " + body.path("name").path("familyName").asString("")).trim();
            name = joined.isEmpty() ? null : joined;
        }
        return new ScimService.Incoming(text(body.path("userName")), name, bool(body.path("active")), text(body.path("externalId")));
    }

    /** The replace / add operations directories send: {@code active}, {@code displayName}, {@code externalId}, with or without a path. */
    private static ScimService.Incoming patched(JsonNode body) {
        String name = null;
        String external = null;
        Boolean active = null;
        for (JsonNode op : body.path("Operations")) {
            if (op.path("op").asString("").equalsIgnoreCase("remove")) {
                continue;
            }
            String path = op.path("path").asString("");
            JsonNode value = op.path("value");
            JsonNode a = path.equalsIgnoreCase("active") ? value : value.path("active");
            JsonNode n = path.equalsIgnoreCase("displayName") || path.equalsIgnoreCase("name.formatted") ? value : value.path("displayName");
            JsonNode x = path.equalsIgnoreCase("externalId") ? value : value.path("externalId");
            active = bool(a) != null ? bool(a) : active;
            name = text(n) != null ? text(n) : name;
            external = text(x) != null ? text(x) : external;
        }
        return new ScimService.Incoming(null, name, active, external);
    }

    private static String text(JsonNode node) {
        return node.isString() && !node.asString().isBlank() ? node.asString() : null;
    }

    /** Some directories send "False" as a string. */
    private static Boolean bool(JsonNode node) {
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        return node.isString() ? Boolean.valueOf(node.asString().equalsIgnoreCase("true")) : null;
    }
}
