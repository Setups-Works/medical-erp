package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.domain.PlatformUser;
import com.setupsworks.marunthagam.modules.platform.repository.BusinessStore;
import com.setupsworks.marunthagam.modules.platform.repository.PlatformUserRepository;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Action;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Approval;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.BreakGlassEvent;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Counts;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Elevation;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Key;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.Setting;
import com.setupsworks.marunthagam.modules.platform.repository.PrivilegedStore.StaffRow;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Privileged access management (SEC-06), the staff side of /platform/privileged-access: the switches, which actions are
 * gated, just-in-time elevation with approval and expiry, two-person approval of destructive actions, hardware keys and
 * break-glass accounts. Every change is a {@code platform_change} row. The approver is never the requester (a CHECK in
 * the database as well). Builder's rules, confidence C (RESEARCHED_ANSWERS R-69): the switches ship OFF.
 */
@Service
public class PrivilegedAccessService {

    static final String VIEW = "platform.privileged.view";
    static final String REQUEST = "platform.privileged.request";
    static final String APPROVE = "platform.privileged.approve";
    static final String MANAGE = "platform.privileged.manage";
    private static final int LIST_LIMIT = 200;
    private static final Set<String> ELEVATION_STATUSES = Set.of("PENDING", "APPROVED", "DENIED", "CANCELLED", "REVOKED");
    private static final Set<String> APPROVAL_STATUSES = Set.of("PENDING", "APPROVED", "DENIED", "CANCELLED", "USED");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,189}\\.[^@\\s]{2,}$");

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedOptions")

    public record Options(List<Setting> settings, List<Action> actions, boolean webauthnConfigured, boolean mfaRequired,
            boolean elevationEnforced, boolean twoPersonEnforced, List<String> permissions, boolean hardwareKeySession,
            boolean breakGlassSession) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "PrivilegedOverview")

    public record Overview(Counts counts, boolean mfaRequired, boolean elevationEnforced, boolean twoPersonEnforced,
            boolean webauthnConfigured, long myKeys) {
    }

    private final PrivilegedStore store;
    private final ReleaseStore changes;
    private final BusinessStore businesses;
    private final PlatformUserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PlatformProperties platform;
    private final WebAuthnService webauthn;
    private final PlatformAccess access;
    private final Clock clock;

    PrivilegedAccessService(PrivilegedStore store, ReleaseStore changes, BusinessStore businesses, PlatformUserRepository users,
            PasswordEncoder passwordEncoder, PlatformProperties platform, WebAuthnService webauthn, PlatformAccess access,
            Clock clock) {
        this.store = store;
        this.changes = changes;
        this.businesses = businesses;
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.platform = platform;
        this.webauthn = webauthn;
        this.access = access;
        this.clock = clock;
    }

    private boolean flag(String code) {
        return store.setting(code).map(s -> s.value() == 1).orElse(false);
    }

    private int number(String code, int fallback) {
        return store.setting(code).map(Setting::value).orElse(fallback);
    }

    /** With "keys required" on, changes of rights need a session that began with a key (a break-glass session passes). */
    private void requireStepUp() {
        if (flag("mfa_required") && !access.hasHardwareKey() && !access.isBreakGlass()) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_MFA_REQUIRED",
                    "Sign in again with your hardware key to do this.");
        }
    }

    private static String clean(String text, String field, int min, int max, String message) {
        String t = text == null ? "" : text.strip();
        if (t.length() < min || t.length() > max || CONTROL.matcher(t).find()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_" + field + "_INVALID", message);
        }
        return t;
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this. Reload and try again.");
    }

    // ---------------------------------------------------------------- reads
    @Transactional(readOnly = true)
    public Options options() {
        access.require(VIEW);
        return new Options(store.settings(), store.actions(), webauthn.configured(), flag("mfa_required"),
                flag("elevation_enforced"), flag("two_person_enforced"), access.currentPermissions(),
                access.hasHardwareKey(), access.isBreakGlass());
    }

    @Transactional(readOnly = true)
    public Overview overview() {
        access.require(VIEW);
        UUID me = access.requireUserId();
        return new Overview(store.counts(clock.instant()), flag("mfa_required"), flag("elevation_enforced"),
                flag("two_person_enforced"), webauthn.configured(), store.keys(me).size());
    }

    @Transactional(readOnly = true)
    public List<StaffRow> staff() {
        access.require(VIEW);
        return store.staff();
    }

    // ---------------------------------------------------------------- switches and gated actions
    @Transactional
    public List<Setting> updateSetting(String code, long version, int value) {
        access.require(MANAGE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Setting s = store.setting(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_SETTING_NOT_FOUND", "That setting doesn't exist."));
        checkRange(s, value);
        if (value == 1 && s.unit().equals("on/off")) {
            if (code.equals("mfa_required")) {
                if (!webauthn.configured()) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_WEBAUTHN_NOT_CONFIGURED",
                            "Hardware keys are not set up on this server yet.");
                }
                if (store.keys(staff).isEmpty() && !access.isBreakGlass()) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_MFA_NEEDS_OWN_KEY",
                            "Register your own key first, or switching this on would lock you out.");
                }
            } else if (store.counts(now).staff() < 2) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_NEEDS_SECOND_PERSON",
                        "Add a second staff member first: nobody could approve anything.");
            }
        }
        if (!store.updateSetting(code, version, value, staff, now)) {
            throw conflict();
        }
        changes.logChange(staff, "PRIVILEGED_SETTING", code, s.label() + ": " + s.value() + " to " + value, now);
        return store.settings();
    }

    private void checkRange(Setting s, int value) {
        int min;
        int max;
        switch (s.code()) {
            case "elevation_default_minutes" -> {
                min = 5;
                max = number("elevation_max_minutes", 480);
            }
            case "elevation_max_minutes" -> {
                min = Math.max(5, number("elevation_default_minutes", 60));
                max = 10080;
            }
            case "request_valid_minutes" -> {
                min = 5;
                max = 10080;
            }
            case "approval_valid_minutes" -> {
                min = 5;
                max = 1440;
            }
            case "break_glass_review_hours" -> {
                // 0 = no reminder.
                min = 0;
                max = 720;
            }
            case "break_glass_minutes" -> {
                min = 5;
                max = 240;
            }
            case "mfa_challenge_seconds" -> {
                min = 30;
                max = 600;
            }
            default -> {
                min = 0;
                max = 1;
            }
        }
        if (value < min || value > max) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_SETTING_RANGE",
                    min == 0 && max == 1 ? "Choose on or off." : "Use a number from " + min + " to " + max + ".");
        }
    }

    @Transactional(readOnly = true)
    public List<Action> actions() {
        access.require(VIEW);
        return store.actions();
    }

    @Transactional
    public Action updateAction(String code, long version, boolean elevationRequired, boolean twoPerson) {
        access.require(MANAGE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Action a = store.action(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_ACTION_NOT_FOUND", "That action isn't gated."));
        if (twoPerson && !a.destructive()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_ACTION_NOT_DESTRUCTIVE",
                    "Only a destructive action can need a second person.");
        }
        if (!store.updateAction(code, version, elevationRequired, twoPerson, staff, now)) {
            throw conflict();
        }
        changes.logChange(staff, "PRIVILEGED_ACTION", code, a.label() + ": elevation " + (elevationRequired ? "needed" : "not needed")
                + ", second person " + (twoPerson ? "needed" : "not needed"), now);
        return store.action(code).orElseThrow();
    }

    // ---------------------------------------------------------------- elevation
    @Transactional(readOnly = true)
    public List<Elevation> elevations(String status) {
        access.require(VIEW);
        String st = status == null ? "" : status.strip();
        if (!st.isEmpty() && !ELEVATION_STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_STATUS_INVALID", "Choose a status from the list.");
        }
        return store.elevations(st, null, LIST_LIMIT);
    }

    @Transactional
    public Elevation requestElevation(String actionCode, Integer minutes, String reason) {
        access.require(REQUEST);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        if (access.isBreakGlass()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_BREAK_GLASS_NO_REQUEST",
                    "A break-glass session already has every right.");
        }
        Action a = store.action(actionCode == null ? "" : actionCode).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "PRIVILEGED_ACTION_NOT_FOUND", "Choose an action from the list."));
        if (!access.has(a.permissionCode())) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_PERMISSION_MISSING",
                    "You don't hold the right this action needs, so elevating wouldn't help.");
        }
        int max = number("elevation_max_minutes", 480);
        int asked = minutes == null ? number("elevation_default_minutes", 60) : minutes;
        if (asked < 5 || asked > max) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_MINUTES_INVALID", "Ask for 5 to " + max + " minutes.");
        }
        String why = clean(reason, "REASON", 10, 300, "Give a reason of 10 to 300 characters.");
        if (store.pendingElevationOf(staff, actionCode) > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_PENDING",
                    "You already have a request waiting for this action.");
        }
        UUID id = Uuids.v7();
        store.insertElevation(id, staff, actionCode, why, asked, now);
        changes.logChange(staff, "ELEVATION_REQUEST", id.toString(), "Asked for " + asked + " minutes: " + a.label() + " (" + why + ")", now);
        return store.elevation(id).orElseThrow();
    }

    @Transactional
    public Elevation decideElevation(UUID id, long version, boolean approve, Integer minutes, String note) {
        access.require(APPROVE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Elevation e = store.elevation(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist."));
        if (e.requestedBy().equals(staff)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_SELF_APPROVAL", "Someone else must decide your request.");
        }
        if (!e.status().equals("PENDING")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_CLOSED", "This request is already " + e.status().toLowerCase(Locale.ROOT) + ".");
        }
        if (lapsed(e.requestedAt(), now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_LAPSED", "This request waited too long. Ask again.");
        }
        String why = note == null || note.isBlank() ? null : clean(note, "NOTE", 1, 300, "Keep the note under 300 characters.");
        if (!approve) {
            if (why == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_NOTE_REQUIRED", "Say why you are refusing.");
            }
            if (!store.denyElevation(id, version, staff, why, now)) {
                throw conflict();
            }
            changes.logChange(staff, "ELEVATION_DENY", id.toString(), "Refused " + e.requestedByName() + ": " + e.actionLabel(), now);
            return store.elevation(id).orElseThrow();
        }
        int granted = minutes == null ? e.minutes() : minutes;
        if (granted < 5 || granted > e.minutes() || granted > number("elevation_max_minutes", 480)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_MINUTES_INVALID",
                    "Grant 5 to " + Math.min(e.minutes(), number("elevation_max_minutes", 480)) + " minutes.");
        }
        if (!store.approveElevation(id, version, staff, why, now, now.plus(Duration.ofMinutes(granted)), now)) {
            throw conflict();
        }
        changes.logChange(staff, "ELEVATION_APPROVE", id.toString(), "Let " + e.requestedByName() + " " + e.actionLabel().toLowerCase(Locale.ROOT)
                + " for " + granted + " minutes", now);
        return store.elevation(id).orElseThrow();
    }

    @Transactional
    public Elevation cancelElevation(UUID id, long version) {
        access.require(REQUEST);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Elevation e = store.elevation(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist."));
        if (!e.requestedBy().equals(staff)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You can cancel only your own request.");
        }
        if (!store.cancelElevation(id, version, now)) {
            if (store.elevation(id).map(x -> !x.status().equals("PENDING")).orElse(false)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_CLOSED", "This request is no longer waiting.");
            }
            throw conflict();
        }
        changes.logChange(staff, "ELEVATION_CANCEL", id.toString(), "Withdrew the request: " + e.actionLabel(), now);
        return store.elevation(id).orElseThrow();
    }

    @Transactional
    public Elevation revokeElevation(UUID id, long version) {
        access.require(APPROVE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Elevation e = store.elevation(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist."));
        if (!store.revokeElevation(id, version, staff, now)) {
            if (!e.status().equals("APPROVED") || e.expiresAt() == null || !e.expiresAt().isAfter(now)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_NOT_ACTIVE", "This elevation is not running.");
            }
            throw conflict();
        }
        changes.logChange(staff, "ELEVATION_REVOKE", id.toString(), "Ended the elevation of " + e.requestedByName() + ": " + e.actionLabel(), now);
        return store.elevation(id).orElseThrow();
    }

    private boolean lapsed(Instant requestedAt, Instant now) {
        return requestedAt.plus(Duration.ofMinutes(number("request_valid_minutes", 1440))).isBefore(now);
    }

    // ---------------------------------------------------------------- two-person approval
    @Transactional(readOnly = true)
    public List<Approval> approvals(String status) {
        access.require(VIEW);
        String st = status == null ? "" : status.strip();
        if (!st.isEmpty() && !APPROVAL_STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_STATUS_INVALID", "Choose a status from the list.");
        }
        return store.approvals(st, LIST_LIMIT);
    }

    @Transactional
    public Approval requestApproval(String actionCode, UUID subjectId, String reason) {
        access.require(REQUEST);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Action a = store.action(actionCode == null ? "" : actionCode).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "PRIVILEGED_ACTION_NOT_FOUND", "Choose an action from the list."));
        if (!a.twoPerson()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_ACTION_NO_SECOND_PERSON",
                    "This action does not need a second person.");
        }
        if (!access.has(a.permissionCode())) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_PERMISSION_MISSING",
                    "You don't hold the right this action needs, so approval wouldn't help.");
        }
        String why = clean(reason, "REASON", 10, 300, "Give a reason of 10 to 300 characters.");
        String label = businesses.find(subjectId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.")).name();
        if (store.pendingApprovalOf(staff, actionCode, subjectId) > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_PENDING", "You already asked for this one.");
        }
        UUID id = Uuids.v7();
        store.insertApproval(id, staff, actionCode, subjectId, label, why, now);
        changes.logChange(staff, "APPROVAL_REQUEST", id.toString(), "Asked a second person to approve: " + a.label() + " (" + label + ")", now);
        return store.approval(id).orElseThrow();
    }

    @Transactional
    public Approval decideApproval(UUID id, long version, boolean approve, String note) {
        access.require(APPROVE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Approval p = store.approval(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist."));
        if (p.requestedBy().equals(staff)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_SELF_APPROVAL", "Someone else must decide your request.");
        }
        if (!p.status().equals("PENDING")) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_CLOSED", "This request is already " + p.status().toLowerCase(Locale.ROOT) + ".");
        }
        if (lapsed(p.requestedAt(), now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_LAPSED", "This request waited too long. Ask again.");
        }
        String why = note == null || note.isBlank() ? null : clean(note, "NOTE", 1, 300, "Keep the note under 300 characters.");
        if (!approve) {
            if (why == null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_NOTE_REQUIRED", "Say why you are refusing.");
            }
            if (!store.denyApproval(id, version, staff, why, now)) {
                throw conflict();
            }
            changes.logChange(staff, "APPROVAL_DENY", id.toString(), "Refused " + p.requestedByName() + ": " + p.actionLabel() + " (" + p.subjectLabel() + ")", now);
            return store.approval(id).orElseThrow();
        }
        Instant until = now.plus(Duration.ofMinutes(number("approval_valid_minutes", 60)));
        if (!store.approve(id, version, staff, why, until, now)) {
            throw conflict();
        }
        changes.logChange(staff, "APPROVAL_APPROVE", id.toString(), "Approved for " + p.requestedByName() + ": " + p.actionLabel() + " (" + p.subjectLabel() + ")", now);
        return store.approval(id).orElseThrow();
    }

    @Transactional
    public Approval cancelApproval(UUID id, long version) {
        access.require(REQUEST);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Approval p = store.approval(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_REQUEST_NOT_FOUND", "That request doesn't exist."));
        if (!p.requestedBy().equals(staff)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "COMMON_PERMISSION_DENIED", "You can cancel only your own request.");
        }
        if (!store.cancelApproval(id, version, now)) {
            if (!p.status().equals("PENDING") && !p.status().equals("APPROVED")) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_REQUEST_CLOSED", "This request is already closed.");
            }
            throw conflict();
        }
        changes.logChange(staff, "APPROVAL_CANCEL", id.toString(), "Withdrew the request: " + p.actionLabel() + " (" + p.subjectLabel() + ")", now);
        return store.approval(id).orElseThrow();
    }

    // ---------------------------------------------------------------- hardware keys
    @Transactional(readOnly = true)
    public List<Key> myKeys() {
        return store.keys(access.requireUserId());
    }

    @Transactional(readOnly = true)
    public List<Key> allKeys() {
        access.require(VIEW);
        return store.keys(null);
    }

    @Transactional
    public void revokeKey(UUID id) {
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        Key k = store.key(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PRIVILEGED_KEY_NOT_FOUND",
                "That key doesn't exist."));
        boolean own = k.userId().equals(staff);
        if (!own) {
            access.require(MANAGE);
            requireStepUp();
        }
        if (own && flag("mfa_required") && store.keys(staff).size() <= 1 && !access.isBreakGlass()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_LAST_KEY",
                    "This is your only key and keys are required. Register another one first.");
        }
        if (!store.revokeKey(id, staff, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_KEY_REVOKED", "This key is already removed.");
        }
        changes.logChange(staff, "SECURITY_KEY_REMOVE", id.toString(), "Removed the key '" + k.label() + "' of " + k.staffName(), now);
    }

    // ---------------------------------------------------------------- break-glass
    @Transactional
    public StaffRow createBreakGlassAccount(String email, String fullName, String password) {
        access.require(MANAGE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        String mail = PlatformUser.normalizeEmail(email);
        if (mail == null || mail.length() > 254 || !EMAIL.matcher(mail).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_EMAIL_INVALID", "Enter a valid email address.");
        }
        String name = clean(fullName, "NAME", 2, 120, "Enter a name of 2 to 120 characters.");
        int min = Math.max(platform.minPasswordLength(), 20);
        if (password == null || password.length() < min || password.length() > 200) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PRIVILEGED_PASSWORD_INVALID",
                    "Use a password of " + min + " to 200 characters. Keep it sealed, offline.");
        }
        if (users.findByEmail(mail).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_EMAIL_TAKEN", "A staff account with this email already exists.");
        }
        PlatformUser user = users.save(new PlatformUser(mail, passwordEncoder.encode(password), name, now));
        users.flush();
        store.setBreakGlass(user.getId(), true);
        users.grantAll(user.getId());
        changes.logChange(staff, "BREAK_GLASS_ACCOUNT_ADD", user.getId().toString(), "Created the break-glass account " + name, now);
        return store.staff().stream().filter(r -> r.id().equals(user.getId())).findFirst().orElseThrow();
    }

    @Transactional
    public StaffRow setBreakGlassActive(UUID userId, boolean active) {
        access.require(MANAGE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        StaffRow row = store.staff().stream().filter(r -> r.id().equals(userId) && r.breakGlass()).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PRIVILEGED_ACCOUNT_NOT_FOUND",
                        "That break-glass account doesn't exist."));
        if (row.active() != active) {
            store.setActive(userId, active, now);
            changes.logChange(staff, "BREAK_GLASS_ACCOUNT", userId.toString(), (active ? "Switched on" : "Switched off") + " the break-glass account " + row.fullName(), now);
        }
        return store.staff().stream().filter(r -> r.id().equals(userId)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<BreakGlassEvent> breakGlassEvents() {
        access.require(VIEW);
        return store.breakGlassEvents(LIST_LIMIT);
    }

    @Transactional
    public BreakGlassEvent reviewBreakGlass(UUID id, long version, String note) {
        access.require(APPROVE);
        requireStepUp();
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        BreakGlassEvent e = store.breakGlassEvent(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PRIVILEGED_EVENT_NOT_FOUND", "That break-glass use doesn't exist."));
        if (e.userId().equals(staff)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PRIVILEGED_SELF_APPROVAL", "Someone else must review this use.");
        }
        if (e.reviewedBy() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PRIVILEGED_ALREADY_REVIEWED", "This use was already reviewed.");
        }
        String why = clean(note, "NOTE", 10, 300, "Write what you checked, 10 to 300 characters.");
        if (!store.reviewBreakGlass(id, version, staff, why, now)) {
            throw conflict();
        }
        changes.logChange(staff, "BREAK_GLASS_REVIEW", id.toString(), "Reviewed the break-glass use by " + e.staffName(), now);
        return store.breakGlassEvent(id).orElseThrow();
    }
}
