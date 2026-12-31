package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchCloneStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.BranchCloneStore.Branch;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Clone set-up (/admin/clone, PLT-31): copy one branch's set-up to another branch of the same business so a new outlet starts configured: number series (with new prefixes, counting from 1), warehouses and their defaults,
 * counters and printer profiles, racks, and who has access. Settings, print templates, roles and the masters (items, parties, prices) are the business's own and every branch already shares them, so there is nothing to
 * copy for those. Nothing is ever overwritten: a kind the target already holds is left out (series and people are added to). Needs tenancy.clone.view to see, tenancy.clone.manage to clone.
 */
@Service
public class BranchCloneService {

    public static final String VIEW = "tenancy.clone.view";
    public static final String MANAGE = "tenancy.clone.manage";
    private static final int PAGE = 10;
    private static final TypeReference<List<KindResult>> RESULTS = new TypeReference<>() {
    };

    @Schema(name = "CloneBranch")
    public record BranchView(String id, String name, String code, String company, boolean headOffice) {
    }

    @Schema(name = "CloneKind")
    public record KindView(String code, String label, String description) {
    }

    @Schema(name = "CloneOptions")
    public record Options(List<BranchView> branches, List<KindView> kinds, List<String> alreadyShared) {
    }

    @Schema(name = "ClonePreviewKind")
    public record PreviewKind(String code, String label, long inSource, long inTarget, String action, String reason) {
    }

    @Schema(name = "ClonePreview")
    public record Preview(List<PreviewKind> kinds) {
    }

    @Schema(name = "CloneKindResult")
    public record KindResult(String code, String label, long copied, long skipped, String note) {
    }

    @Schema(name = "CloneRun")
    public record RunView(String id, String sourceId, String sourceName, String targetId, String targetName, List<KindResult> results, long copied, String by, Instant at) {
    }

    @Schema(name = "CloneHistory")
    public record History(List<RunView> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CloneRequest")
    public record CloneRequest(UUID id, UUID sourceBranchId, UUID targetBranchId, List<String> kinds) {
    }

    private final BranchCloneStore store;
    private final List<BranchCloner> cloners;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final JsonMapper json;
    private final Clock clock;

    BranchCloneService(BranchCloneStore store, List<BranchCloner> cloners, PermissionChecker permissions, AuditRecorder audit, JsonMapper json, Clock clock) {
        this.store = store;
        this.cloners = cloners.stream().sorted(Comparator.comparing(BranchCloner::code)).toList();
        this.permissions = permissions;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        return new Options(store.branches(TenantContext.requireTenantId()).stream().map(b -> new BranchView(b.id().toString(), b.name(), b.code(), b.company(), b.headOffice())).toList(),
                cloners.stream().map(c -> new KindView(c.code(), c.label(), c.description())).toList(),
                List.of("Settings", "Print templates", "Roles and permissions", "Items, parties, prices and other masters"));
    }

    @Transactional(readOnly = true)
    public Preview preview(UUID source, UUID target) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        checkBranches(tenantId, source, target);
        List<PreviewKind> out = new ArrayList<>();
        for (BranchCloner c : cloners) {
            long in = c.count(tenantId, source);
            long has = c.count(tenantId, target);
            String action;
            String reason = null;
            if (in == 0) {
                action = "NOTHING";
                reason = "The source branch has none.";
            } else if (has > 0 && !c.mergeable()) {
                action = "SKIP";
                reason = "The new branch already has some, so nothing is copied over them.";
            } else if (has > 0) {
                action = "ADD";
                reason = "Only what the new branch lacks is added.";
            } else {
                action = "COPY";
            }
            out.add(new PreviewKind(c.code(), c.label(), in, has, action, reason));
        }
        return new Preview(out);
    }

    @Transactional
    public RunView clone(CloneRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElseThrow();
        if (r.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't clone twice.");
        }
        BranchCloneStore.Log replay = store.find(tenantId, r.id()).orElse(null);
        if (replay != null) {
            return view(replay);
        }
        checkBranches(tenantId, r.sourceBranchId(), r.targetBranchId());
        if (r.kinds() == null || r.kinds().isEmpty()) {
            throw invalid("kinds", "Choose at least one thing to copy.");
        }
        Map<String, BranchCloner> byCode = cloners.stream().collect(Collectors.toMap(BranchCloner::code, Function.identity()));
        if (!byCode.keySet().containsAll(r.kinds())) {
            throw invalid("kinds", "One of the things to copy is not known.");
        }
        Instant now = clock.instant();
        List<KindResult> results = new ArrayList<>();
        long total = 0;
        for (BranchCloner c : cloners) {
            if (!r.kinds().contains(c.code())) {
                continue;
            }
            long in = c.count(tenantId, r.sourceBranchId());
            long has = c.count(tenantId, r.targetBranchId());
            if (in == 0) {
                results.add(new KindResult(c.code(), c.label(), 0, 0, "The source branch has none."));
            } else if (has > 0 && !c.mergeable()) {
                results.add(new KindResult(c.code(), c.label(), 0, in, "The new branch already has some, so nothing was copied over them."));
            } else {
                BranchCloner.Outcome o = c.copy(tenantId, r.sourceBranchId(), r.targetBranchId(), by, now);
                total += o.copied();
                results.add(new KindResult(c.code(), c.label(), o.copied(), o.skipped(), o.note()));
            }
        }
        store.insert(tenantId, r.id(), r.sourceBranchId(), r.targetBranchId(), json.writeValueAsString(r.kinds()), json.writeValueAsString(results), total, by, now);
        long copied = total;
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BRANCH_CLONE, r.id().toString(), "Cloned the set-up of one branch to another (" + copied + " rows)"));
        return view(store.find(tenantId, r.id()).orElseThrow());
    }

    @Transactional(readOnly = true)
    public History history(Integer page) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        int p = Math.max(page == null ? 0 : page, 0);
        long total = store.count(tenantId);
        return new History(store.history(tenantId, PAGE, p * PAGE).stream().map(this::view).toList(), p, PAGE, total, (int) ((total + PAGE - 1) / PAGE));
    }

    private RunView view(BranchCloneStore.Log l) {
        return new RunView(l.id().toString(), l.sourceId().toString(), l.sourceName(), l.targetId().toString(), l.targetName(), json.readValue(l.result(), RESULTS), l.copied(), l.by(), l.at());
    }

    private void checkBranches(UUID tenantId, UUID source, UUID target) {
        List<Branch> branches = store.branches(tenantId);
        if (source == null || branches.stream().noneMatch(b -> b.id().equals(source))) {
            throw invalid("sourceBranchId", "Choose the branch to copy from.");
        }
        if (target == null || branches.stream().noneMatch(b -> b.id().equals(target))) {
            throw invalid("targetBranchId", "Choose the branch to copy to.");
        }
        if (source.equals(target)) {
            throw invalid("targetBranchId", "Choose a different branch to copy to.");
        }
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "CLONE_INVALID", message).setProperty("field", field);
    }
}
