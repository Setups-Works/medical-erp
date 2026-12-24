package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformChange;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformChoice;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformFlag;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformFlagOverride;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.DesktopRelease;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore.PlatformTenant;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * /platform/releases (PLT-39): feature flags, release channels and the staged desktop rollout, for Marunthagam staff.
 * Rules (builder's, Prakalya to confirm): a flag is on for a tenant when an override says so, else when it is on for
 * everyone, else when the tenant is on the early-access channel and the flag is on for early access. A desktop
 * release moves through the rollout stages in order (DRAFT, then each stage, COMPLETE at the last), can be halted
 * while rolling out and resumed where it stopped. Not built: automatic halt on crash rate (needs crash telemetry
 * from the desktop app, DSK-01) and staged rollout by tenant. Every change goes to {@code platform_change}.
 */
@Service
public class ReleaseAdminService {

    static final String VIEW = "platform.release.view";
    static final String MANAGE = "platform.release.manage";
    private static final Pattern FLAG_CODE = Pattern.compile("^[a-z][a-z0-9_.-]{2,59}$");
    private static final Pattern APP_VERSION = Pattern.compile("^[0-9]+\\.[0-9]+\\.[0-9]+(-[0-9A-Za-z.]+)?$");
    private static final int CHANGES = 50;
    private static final int TENANT_LIMIT = 20;

    public record PlatformReleaseOptions(List<PlatformChoice> channels, List<Integer> stages) {
    }

    private final ReleaseStore store;
    private final PlatformAccess access;
    private final Clock clock;

    ReleaseAdminService(ReleaseStore store, PlatformAccess access, Clock clock) {
        this.store = store;
        this.access = access;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- reads
    @Transactional(readOnly = true)
    public PlatformReleaseOptions options() {
        access.require(VIEW);
        return new PlatformReleaseOptions(store.channels(), store.stages());
    }

    @Transactional(readOnly = true)
    public List<PlatformFlag> flags() {
        access.require(VIEW);
        return store.flags();
    }

    @Transactional(readOnly = true)
    public List<PlatformFlagOverride> overrides(String code) {
        access.require(VIEW);
        flagOrThrow(code);
        return store.overrides(code);
    }

    @Transactional(readOnly = true)
    public List<PlatformTenant> tenants(String query) {
        access.require(VIEW);
        return store.tenants(query == null ? "" : query.trim(), TENANT_LIMIT);
    }

    @Transactional(readOnly = true)
    public List<DesktopRelease> releases() {
        access.require(VIEW);
        return store.releases();
    }

    @Transactional(readOnly = true)
    public List<PlatformChange> changes() {
        access.require(VIEW);
        return store.changes(CHANGES);
    }

    // ---------------------------------------------------------------- flags
    @Transactional
    public PlatformFlag createFlag(String code, String name, String description, boolean enabled, boolean early) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        String c = code == null ? "" : code.trim();
        if (!FLAG_CODE.matcher(c).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_FLAG_CODE_INVALID",
                    "Use 3 to 60 lower-case letters, digits, dots, dashes or underscores, starting with a letter.");
        }
        Instant now = clock.instant();
        if (!store.insertFlag(c, name.trim(), description == null ? "" : description.trim(), enabled, early, staff,
                now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PLATFORM_FLAG_EXISTS", "A flag with this code already exists.");
        }
        store.logChange(staff, "FLAG_CREATE", c, "Created flag " + c + describe(enabled, early), now);
        return flagOrThrow(c);
    }

    @Transactional
    public PlatformFlag updateFlag(String code, long version, String name, String description, boolean enabled,
            boolean early) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        flagOrThrow(code);
        Instant now = clock.instant();
        if (!store.updateFlag(code, version, name.trim(), description == null ? "" : description.trim(), enabled,
                early, staff, now)) {
            throw conflict();
        }
        store.logChange(staff, "FLAG_UPDATE", code, "Changed flag " + code + describe(enabled, early), now);
        return flagOrThrow(code);
    }

    @Transactional
    public void setOverride(String code, UUID tenantId, boolean enabled) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        flagOrThrow(code);
        PlatformTenant tenant = tenantOrThrow(tenantId);
        Instant now = clock.instant();
        store.upsertOverride(code, tenantId, enabled, staff, now);
        store.logChange(staff, "FLAG_OVERRIDE", code,
                "Turned " + code + (enabled ? " on" : " off") + " for " + tenant.name(), now);
    }

    @Transactional
    public void clearOverride(String code, UUID tenantId) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        flagOrThrow(code);
        PlatformTenant tenant = tenantOrThrow(tenantId);
        if (!store.deleteOverride(code, tenantId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PLATFORM_OVERRIDE_NOT_FOUND",
                    "This business has no override for the flag.");
        }
        store.logChange(staff, "FLAG_OVERRIDE_CLEAR", code,
                "Removed the " + code + " override for " + tenant.name(), clock.instant());
    }

    // ---------------------------------------------------------------- channels
    @Transactional
    public PlatformTenant setChannel(UUID tenantId, String channel) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        PlatformTenant tenant = tenantOrThrow(tenantId);
        if (store.channels().stream().noneMatch(c -> c.code().equals(channel))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_CHANNEL_UNKNOWN", "Choose a release channel.");
        }
        Instant now = clock.instant();
        store.setChannel(tenantId, channel, staff, now);
        store.logChange(staff, "CHANNEL", tenant.name(), "Moved " + tenant.name() + " to " + channel, now);
        return tenantOrThrow(tenantId);
    }

    // ---------------------------------------------------------------- desktop releases
    @Transactional
    public DesktopRelease createRelease(String appVersion, String channel, String notes) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        String v = appVersion == null ? "" : appVersion.trim();
        if (!APP_VERSION.matcher(v).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_RELEASE_VERSION_INVALID",
                    "Use a version like 1.4.0 or 1.4.0-beta.1.");
        }
        if (store.channels().stream().noneMatch(c -> c.code().equals(channel))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PLATFORM_CHANNEL_UNKNOWN", "Choose a release channel.");
        }
        UUID id = Uuids.v7();
        Instant now = clock.instant();
        if (!store.insertRelease(id, v, channel, notes == null ? "" : notes.trim(), staff, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PLATFORM_RELEASE_EXISTS",
                    "This version is already listed on that channel.");
        }
        store.logChange(staff, "RELEASE_CREATE", v, "Listed desktop " + v + " on " + channel, now);
        return releaseOrThrow(id);
    }

    /** Next stage: DRAFT goes to the first stage, a stage to the next, the last stage completes the release. */
    @Transactional
    public DesktopRelease advance(UUID id, long version) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        DesktopRelease r = releaseOrThrow(id);
        if (!r.status().equals("DRAFT") && !r.status().equals("ROLLING_OUT")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PLATFORM_RELEASE_NOT_ADVANCEABLE",
                    r.status().equals("HALTED") ? "Resume the release before moving it on."
                            : "This release is already at everyone.");
        }
        List<Integer> stages = store.stages();
        int next = stages.stream().filter(p -> p > r.rolloutPercent()).findFirst().orElseThrow();
        boolean last = next == stages.get(stages.size() - 1);
        move(r, version, last ? "COMPLETE" : "ROLLING_OUT", next, null, staff, "RELEASE_ADVANCE",
                "Moved desktop " + r.appVersion() + " to " + next + " %");
        return releaseOrThrow(id);
    }

    @Transactional
    public DesktopRelease halt(UUID id, long version, String reason) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        DesktopRelease r = releaseOrThrow(id);
        if (!r.status().equals("ROLLING_OUT")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PLATFORM_RELEASE_NOT_HALTABLE",
                    "Only a release that is rolling out can be halted.");
        }
        move(r, version, "HALTED", r.rolloutPercent(), reason.trim(), staff, "RELEASE_HALT",
                "Halted desktop " + r.appVersion() + " at " + r.rolloutPercent() + " %: " + reason.trim());
        return releaseOrThrow(id);
    }

    @Transactional
    public DesktopRelease resume(UUID id, long version) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        DesktopRelease r = releaseOrThrow(id);
        if (!r.status().equals("HALTED")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PLATFORM_RELEASE_NOT_HALTED", "This release isn't halted.");
        }
        move(r, version, "ROLLING_OUT", r.rolloutPercent(), null, staff, "RELEASE_RESUME",
                "Resumed desktop " + r.appVersion() + " at " + r.rolloutPercent() + " %");
        return releaseOrThrow(id);
    }

    private void move(DesktopRelease r, long version, String status, int percent, String haltReason, UUID staff,
            String action, String summary) {
        Instant now = clock.instant();
        if (!store.moveRelease(r.id(), version, status, percent, haltReason, staff, now)) {
            throw conflict();
        }
        store.logChange(staff, action, r.appVersion(), summary, now);
    }

    // ---------------------------------------------------------------- helpers
    private PlatformFlag flagOrThrow(String code) {
        return store.flag(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PLATFORM_FLAG_NOT_FOUND",
                "We couldn't find that flag."));
    }

    private PlatformTenant tenantOrThrow(UUID id) {
        return store.tenant(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_TENANT_NOT_FOUND", "We couldn't find that business."));
    }

    private DesktopRelease releaseOrThrow(UUID id) {
        return store.release(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_RELEASE_NOT_FOUND", "We couldn't find that release."));
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone changed this just now. Reload and try again.");
    }

    private static String describe(boolean enabled, boolean early) {
        return " (everyone " + (enabled ? "on" : "off") + ", early access " + (early ? "on" : "off") + ")";
    }
}
