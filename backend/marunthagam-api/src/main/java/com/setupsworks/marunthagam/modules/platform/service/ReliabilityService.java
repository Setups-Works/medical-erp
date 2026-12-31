package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Backup;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Budget;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Copy;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Drill;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Measurement;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Pitr;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Setting;
import com.setupsworks.marunthagam.modules.platform.repository.ReliabilityStore.Tier;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reliability (/platform/reliability): one honest view of how recoverable and how fast the service is, for Marunthagam staff. Point-in-time recovery against the tier's RPO, the newest backup and its copy in a second region
 * (encrypted, locked, protected from deletion, under separate credentials: SEC-15), the monthly timed restore drill against the tier's RTO (PLT-41), and the latest performance measurements against their budgets
 * (PLT-43). The host does the recovering; this service records what the operator's tools report and says plainly what is not yet true. Needs platform.reliability.view to read and .manage to change or record.
 */
@Service
public class ReliabilityService {

    public static final String VIEW = "platform.reliability.view";
    public static final String MANAGE = "platform.reliability.manage";
    private static final int HISTORY = 12;
    private static final int TREND = 8;

    @Schema(name = "ReliabilityTier")
    public record TierView(String code, String label, double availabilityPct, int rpoMinutes, int rtoMinutes, boolean active) {
    }

    @Schema(name = "ReliabilitySetting")
    public record SettingView(String code, String label, Integer intValue, String textValue, String unit, long version) {
    }

    @Schema(name = "ReliabilityCheck")
    public record CheckView(String code, String label, String status, String detail) {
    }

    @Schema(name = "ReliabilityPitr")
    public record PitrView(boolean enabled, int retentionDays, Instant earliestRestorePoint, Integer archiveLagMinutes, Instant reportedAt) {
    }

    @Schema(name = "ReliabilityCopy")
    public record CopyView(String id, String region, boolean encrypted, String keyRef, Instant immutableUntil, boolean deletionProtected, boolean separateCredentials, Instant verifiedAt) {
    }

    @Schema(name = "ReliabilityBackup")
    public record BackupView(String id, String status, Instant finishedAt, Long sizeBytes, boolean uploaded, List<CopyView> copies) {
    }

    @Schema(name = "ReliabilityDrill")
    public record DrillView(String id, Instant startedAt, Instant finishedAt, int durationSeconds, boolean passed, int rtoTargetMinutes, boolean withinRto, String note, String by) {
    }

    @Schema(name = "ReliabilityMeasurement")
    public record MeasurementView(double valueMs, String buildRef, String source, Instant measuredAt) {
    }

    @Schema(name = "ReliabilityBudget")
    public record BudgetView(String code, String label, Integer percentile, int thresholdMs, String measuredOn, MeasurementView latest, boolean passed, boolean stale, List<MeasurementView> trend) {
    }

    @Schema(name = "Reliability")
    public record Overview(TierView tier, List<TierView> tiers, List<CheckView> checks, PitrView pitr, List<SettingView> settings, List<BackupView> backups, List<DrillView> drills, List<BudgetView> budgets, boolean canManage) {
    }

    @Schema(name = "ReliabilitySettingRequest")
    public record SettingRequest(Integer intValue, String textValue) {
    }

    @Schema(name = "ReliabilityCopyRequest")
    public record CopyRequest(UUID id, UUID backupRunId, String region, boolean encrypted, String keyRef, Instant immutableUntil, boolean deletionProtected, boolean separateCredentials, Instant verifiedAt) {
    }

    @Schema(name = "ReliabilityDrillRequest")
    public record DrillRequest(UUID id, UUID backupRunId, Instant startedAt, Instant finishedAt, boolean passed, String note) {
    }

    @Schema(name = "ReliabilityPitrRequest")
    public record PitrRequest(Instant earliestRestorePoint, Integer archiveLagMinutes) {
    }

    @Schema(name = "ReliabilityMeasurementItem")
    public record MeasurementItem(UUID id, String code, Double valueMs, Instant measuredAt) {
    }

    @Schema(name = "ReliabilityMeasurementsRequest")
    public record MeasurementsRequest(String source, String buildRef, List<MeasurementItem> items) {
    }

    private final ReliabilityStore store;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final HealthProperties health;
    private final Clock clock;

    ReliabilityService(ReliabilityStore store, ReleaseStore changes, PlatformAccess access, HealthProperties health, Clock clock) {
        this.store = store;
        this.changes = changes;
        this.access = access;
        this.health = health;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- overview

    @Transactional(readOnly = true)
    public Overview overview() {
        access.require(VIEW);
        Instant now = clock.instant();
        Map<String, Setting> settings = store.settings().stream().collect(Collectors.toMap(Setting::code, Function.identity()));
        List<Tier> tiers = store.tiers();
        Tier tier = tiers.stream().filter(t -> t.code().equals(text(settings, "active_tier"))).findFirst().orElse(tiers.get(0));
        List<Backup> backups = store.backups(HISTORY);
        Map<UUID, List<Copy>> copies = store.copies(backups.stream().map(Backup::id).toList()).stream().collect(Collectors.groupingBy(Copy::backupRunId));
        List<Drill> drills = store.drills(HISTORY);
        List<Budget> budgets = store.budgets();
        Map<String, List<Measurement>> measured = budgets.stream().collect(Collectors.toMap(Budget::code, b -> store.measurements(b.code(), TREND)));
        Pitr pitr = store.pitr().orElse(null);
        List<CheckView> checks = checks(now, settings, tier, backups, copies, drills, budgets, measured, pitr);
        return new Overview(tierView(tier, tier), tiers.stream().map(t -> tierView(t, tier)).toList(), checks,
                new PitrView(num(settings, "pitr_enabled") == 1, num(settings, "pitr_retention_days"), pitr == null ? null : pitr.earliestRestorePoint(), pitr == null ? null : pitr.archiveLagMinutes(), pitr == null ? null : pitr.reportedAt()),
                settings.values().stream().sorted(java.util.Comparator.comparing(Setting::code)).map(s -> new SettingView(s.code(), s.label(), s.intValue(), s.textValue(), s.unit(), s.version())).toList(),
                backups.stream().map(b -> new BackupView(b.id().toString(), b.status(), b.finishedAt(), b.sizeBytes(), b.uploaded(), copies.getOrDefault(b.id(), List.of()).stream().map(ReliabilityService::copyView).toList())).toList(),
                drills.stream().map(d -> drillView(d)).toList(),
                budgets.stream().map(b -> budgetView(b, measured.get(b.code()), now, num(settings, "perf_stale_days"))).toList(), access.has(MANAGE));
    }

    private static TierView tierView(Tier t, Tier active) {
        return new TierView(t.code(), t.label(), t.availabilityPct(), t.rpoMinutes(), t.rtoMinutes(), t.code().equals(active.code()));
    }

    private static CopyView copyView(Copy c) {
        return new CopyView(c.id().toString(), c.region(), c.encrypted(), c.keyRef(), c.immutableUntil(), c.deletionProtected(), c.separateCredentials(), c.verifiedAt());
    }

    private static DrillView drillView(Drill d) {
        return new DrillView(d.id().toString(), d.startedAt(), d.finishedAt(), d.durationSeconds(), d.passed(), d.rtoTargetMinutes(), d.durationSeconds() <= d.rtoTargetMinutes() * 60L, d.note(), d.by());
    }

    private static BudgetView budgetView(Budget b, List<Measurement> list, Instant now, int staleDays) {
        Measurement latest = list.isEmpty() ? null : list.get(0);
        boolean passed = latest != null && latest.valueMs() <= b.thresholdMs();
        boolean stale = latest != null && latest.measuredAt().isBefore(now.minus(Duration.ofDays(staleDays)));
        return new BudgetView(b.code(), b.label(), b.percentile(), b.thresholdMs(), b.measuredOn(), latest == null ? null : new MeasurementView(latest.valueMs(), latest.buildRef(), latest.source(), latest.measuredAt()), passed, stale,
                list.stream().map(m -> new MeasurementView(m.valueMs(), m.buildRef(), m.source(), m.measuredAt())).toList());
    }

    private static String text(Map<String, Setting> s, String code) {
        Setting v = s.get(code);
        return v == null || v.textValue() == null ? "" : v.textValue();
    }

    private static int num(Map<String, Setting> s, String code) {
        Setting v = s.get(code);
        return v == null || v.intValue() == null ? 0 : v.intValue();
    }

    private List<CheckView> checks(Instant now, Map<String, Setting> settings, Tier tier, List<Backup> backups, Map<UUID, List<Copy>> copies, List<Drill> drills, List<Budget> budgets, Map<String, List<Measurement>> measured, Pitr pitr) {
        List<CheckView> out = new ArrayList<>();
        // Point-in-time recovery against the tier's RPO.
        if (num(settings, "pitr_enabled") != 1) {
            out.add(check("PITR", "Point-in-time recovery", "PILOT".equals(tier.code()) ? "WARN" : "FAIL", "Point-in-time recovery is not switched on at the database. The " + tier.label() + " tier needs it for a " + tier.rpoMinutes() + " minute RPO."));
        } else if (pitr == null || pitr.reportedAt().isBefore(now.minus(Duration.ofHours(24)))) {
            out.add(check("PITR", "Point-in-time recovery", "WARN", "It is on, but the database has not reported its recovery window in the last 24 hours."));
        } else if (pitr.archiveLagMinutes() > tier.rpoMinutes()) {
            out.add(check("PITR", "Point-in-time recovery", "FAIL", "The log archive is " + pitr.archiveLagMinutes() + " minutes behind; the " + tier.label() + " tier allows " + tier.rpoMinutes() + "."));
        } else if (Duration.between(pitr.earliestRestorePoint(), now).toDays() < num(settings, "pitr_retention_days") - 1) {
            out.add(check("PITR", "Point-in-time recovery", "WARN", "History reaches back only to " + pitr.earliestRestorePoint() + ", less than the " + num(settings, "pitr_retention_days") + " days promised."));
        } else {
            out.add(check("PITR", "Point-in-time recovery", "OK", "On, " + pitr.archiveLagMinutes() + " minutes behind (limit " + tier.rpoMinutes() + "), history back to " + pitr.earliestRestorePoint() + "."));
        }
        Backup good = backups.stream().filter(b -> "SUCCEEDED".equals(b.status())).findFirst().orElse(null);
        if (good == null) {
            out.add(check("BACKUP", "Newest backup", "FAIL", "No backup has finished successfully."));
        } else {
            long hours = Duration.between(good.finishedAt(), now).toHours();
            out.add(check("BACKUP", "Newest backup", hours > health.backupCriticalHours() ? "FAIL" : hours > health.backupWarnHours() ? "WARN" : "OK", "Finished " + hours + " hours ago" + (good.uploaded() ? ", copied off the server." : ", kept on the server only.")));
        }
        // SEC-15: the copy in a second region.
        String primary = text(settings, "primary_region");
        List<Copy> mine = good == null ? List.of() : copies.getOrDefault(good.id(), List.of());
        List<Copy> far = mine.stream().filter(c -> !c.region().equals(primary)).toList();
        if (good == null) {
            out.add(check("COPY", "Second-region copy", "UNKNOWN", "There is no backup to copy yet."));
            out.add(check("ENCRYPTED", "Copy is encrypted", "UNKNOWN", "There is no backup to copy yet."));
            out.add(check("IMMUTABLE", "Copy is locked (immutable)", "UNKNOWN", "There is no backup to copy yet."));
            out.add(check("PROTECTED", "Copy is protected from deletion", "UNKNOWN", "There is no backup to copy yet."));
            out.add(check("CREDENTIALS", "Copy uses separate credentials", "UNKNOWN", "There is no backup to copy yet."));
        } else if (primary.isBlank()) {
            out.add(check("COPY", "Second-region copy", "UNKNOWN", "Set the database region so a copy in another region can be told apart."));
            out.add(check("ENCRYPTED", "Copy is encrypted", "UNKNOWN", "Needs the region first."));
            out.add(check("IMMUTABLE", "Copy is locked (immutable)", "UNKNOWN", "Needs the region first."));
            out.add(check("PROTECTED", "Copy is protected from deletion", "UNKNOWN", "Needs the region first."));
            out.add(check("CREDENTIALS", "Copy uses separate credentials", "UNKNOWN", "Needs the region first."));
        } else if (far.isEmpty()) {
            out.add(check("COPY", "Second-region copy", "FAIL", "The newest backup has no copy outside " + primary + "."));
            for (String[] c : new String[][] { { "ENCRYPTED", "Copy is encrypted" }, { "IMMUTABLE", "Copy is locked (immutable)" }, { "PROTECTED", "Copy is protected from deletion" }, { "CREDENTIALS", "Copy uses separate credentials" } }) {
                out.add(check(c[0], c[1], "FAIL", "There is no second-region copy."));
            }
        } else {
            out.add(check("COPY", "Second-region copy", "OK", "Copied to " + far.stream().map(Copy::region).collect(Collectors.joining(", ")) + "."));
            out.add(check("ENCRYPTED", "Copy is encrypted", far.stream().allMatch(Copy::encrypted) ? "OK" : "FAIL", far.stream().allMatch(Copy::encrypted) ? "Encrypted with a key kept apart from the data." : "A second-region copy is not encrypted."));
            Instant minLock = now.plus(Duration.ofDays(num(settings, "min_lock_days")));
            boolean locked = far.stream().anyMatch(c -> c.immutableUntil() != null && !c.immutableUntil().isBefore(minLock));
            boolean someLock = far.stream().anyMatch(c -> c.immutableUntil() != null && c.immutableUntil().isAfter(now));
            out.add(check("IMMUTABLE", "Copy is locked (immutable)", locked ? "OK" : someLock ? "WARN" : "FAIL", locked ? "Locked for at least " + num(settings, "min_lock_days") + " more days." : someLock ? "Locked, but for less than " + num(settings, "min_lock_days") + " more days." : "The copy is not locked: it can be changed or deleted."));
            out.add(check("PROTECTED", "Copy is protected from deletion", far.stream().allMatch(Copy::deletionProtected) ? "OK" : "FAIL", far.stream().allMatch(Copy::deletionProtected) ? "Deletion protection is on." : "Deletion protection is off on a second-region copy."));
            out.add(check("CREDENTIALS", "Copy uses separate credentials", far.stream().allMatch(Copy::separateCredentials) ? "OK" : "FAIL", far.stream().allMatch(Copy::separateCredentials) ? "Written with credentials that can't reach the live system." : "The copy shares credentials with the live system: whoever holds them could erase both."));
        }
        // PLT-41: the timed restore drill against the RTO.
        Drill last = drills.isEmpty() ? null : drills.get(0);
        int due = num(settings, "drill_interval_days");
        if (last == null) {
            out.add(check("DRILL", "Restore drill", "WARN", "No restore drill has been recorded. One is due every " + due + " days."));
        } else if (!last.passed()) {
            out.add(check("DRILL", "Restore drill", "FAIL", "The last drill (" + last.finishedAt() + ") did not restore cleanly."));
        } else if (last.durationSeconds() > tier.rtoMinutes() * 60L) {
            out.add(check("DRILL", "Restore drill", "FAIL", "The last drill took " + last.durationSeconds() / 60 + " minutes; the " + tier.label() + " tier allows " + tier.rtoMinutes() + "."));
        } else if (last.finishedAt().isBefore(now.minus(Duration.ofDays(due)))) {
            out.add(check("DRILL", "Restore drill", "WARN", "The last drill was on " + last.finishedAt() + ", more than " + due + " days ago."));
        } else {
            out.add(check("DRILL", "Restore drill", "OK", "Last drill took " + last.durationSeconds() / 60 + " minutes (limit " + tier.rtoMinutes() + "), on " + last.finishedAt() + "."));
        }
        // PLT-43: the budgets.
        long over = budgets.stream().filter(b -> !measured.get(b.code()).isEmpty() && measured.get(b.code()).get(0).valueMs() > b.thresholdMs()).count();
        long none = budgets.stream().filter(b -> measured.get(b.code()).isEmpty()).count();
        out.add(check("BUDGETS", "Performance budgets", over > 0 ? "FAIL" : none == budgets.size() ? "UNKNOWN" : none > 0 ? "WARN" : "OK",
                over > 0 ? over + " of " + budgets.size() + " budgets are broken by the latest measurement." : none == budgets.size() ? "Nothing has been measured yet." : none > 0 ? none + " budgets have no measurement yet." : "Every budget is met by the latest measurement."));
        return out;
    }

    private static CheckView check(String code, String label, String status, String detail) {
        return new CheckView(code, label, status, detail);
    }

    // ---------------------------------------------------------------- changes

    @Transactional
    public List<SettingView> updateSetting(String code, long version, SettingRequest r) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Setting s = store.setting(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "RELIABILITY_SETTING_NOT_FOUND", "That setting doesn't exist."));
        Integer intValue = s.intValue() == null ? null : r.intValue();
        String textValue = s.intValue() == null ? (r.textValue() == null ? "" : r.textValue().trim()) : null;
        if (s.intValue() != null) {
            if (intValue == null || intValue < 0 || intValue > 3650 || ("on/off".equals(s.unit()) && intValue > 1) || (!"on/off".equals(s.unit()) && intValue < 1)) {
                throw invalid("intValue", "on/off".equals(s.unit()) ? "Choose on or off." : "Use a number from 1 to 3650.");
            }
        } else if ("tier".equals(s.unit())) {
            if (store.tiers().stream().noneMatch(t -> t.code().equals(textValue))) {
                throw invalid("textValue", "Choose one of the tiers.");
            }
        } else if (!textValue.isEmpty() && !textValue.matches("^[a-z0-9-]{2,40}$")) {
            throw invalid("textValue", "Use 2 to 40 lower-case letters, digits or dashes, as the provider names the region.");
        }
        if (!store.updateSetting(code, version, intValue, textValue, staff, clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this. Reload and try again.");
        }
        changes.logChange(staff, "RELIABILITY_SETTING", code, s.label() + ": " + (s.intValue() == null ? s.textValue() : s.intValue()) + " to " + (intValue == null ? textValue : intValue), clock.instant());
        return overviewSettings();
    }

    private List<SettingView> overviewSettings() {
        return store.settings().stream().map(s -> new SettingView(s.code(), s.label(), s.intValue(), s.textValue(), s.unit(), s.version())).toList();
    }

    @Transactional
    public CopyView recordCopy(CopyRequest r) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        if (r.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't record twice.");
        }
        if (r.backupRunId() == null || !store.backupExists(r.backupRunId())) {
            throw invalid("backupRunId", "Choose one of the recorded backups.");
        }
        String region = r.region() == null ? "" : r.region().trim();
        if (!region.matches("^[a-z0-9-]{2,40}$")) {
            throw invalid("region", "Use 2 to 40 lower-case letters, digits or dashes, as the provider names the region.");
        }
        String key = r.keyRef() == null || r.keyRef().isBlank() ? null : r.keyRef().trim();
        if (key != null && key.length() > 80) {
            throw invalid("keyRef", "Keep the key name to 80 characters.");
        }
        if (r.encrypted() && key == null) {
            throw invalid("keyRef", "Name the key the copy is encrypted with (the name, never the key).");
        }
        if (r.immutableUntil() != null && r.immutableUntil().isBefore(now.minus(Duration.ofDays(3650)))) {
            throw invalid("immutableUntil", "Enter the date the lock ends.");
        }
        Copy c = new Copy(r.id(), r.backupRunId(), region, r.encrypted(), key, r.immutableUntil(), r.deletionProtected(), r.separateCredentials(), r.verifiedAt());
        store.saveCopy(c, staff);
        changes.logChange(staff, "BACKUP_COPY", r.backupRunId().toString(), "Recorded a backup copy in " + region + (r.immutableUntil() != null ? ", locked until " + r.immutableUntil() : ", not locked"), now);
        return copyView(store.copies(List.of(r.backupRunId())).stream().filter(x -> x.region().equals(region)).findFirst().orElseThrow());
    }

    @Transactional
    public DrillView recordDrill(DrillRequest r) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        if (r.id() == null) {
            throw invalid("id", "Send a client-made id so a retry doesn't record twice.");
        }
        Drill replay = store.findDrill(r.id()).orElse(null);
        if (replay != null) {
            return drillView(replay);
        }
        if (r.startedAt() == null || r.finishedAt() == null) {
            throw invalid("startedAt", "Enter when the drill started and when it finished.");
        }
        if (r.finishedAt().isBefore(r.startedAt())) {
            throw invalid("finishedAt", "The drill can't finish before it started.");
        }
        if (r.finishedAt().isAfter(now.plus(Duration.ofMinutes(5)))) {
            throw invalid("finishedAt", "The drill can't finish in the future.");
        }
        if (Duration.between(r.startedAt(), r.finishedAt()).toDays() > 7) {
            throw invalid("finishedAt", "A drill that lasted over 7 days is a mistake: check the times.");
        }
        if (r.backupRunId() != null && !store.backupExists(r.backupRunId())) {
            throw invalid("backupRunId", "Choose one of the recorded backups.");
        }
        String note = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        if (note != null && note.length() > 300) {
            throw invalid("note", "Keep the note to 300 characters.");
        }
        Map<String, Setting> settings = store.settings().stream().collect(Collectors.toMap(Setting::code, Function.identity()));
        List<Tier> tiers = store.tiers();
        Tier tier = tiers.stream().filter(t -> t.code().equals(text(settings, "active_tier"))).findFirst().orElse(tiers.get(0));
        store.insertDrill(r.id(), r.backupRunId(), r.startedAt(), r.finishedAt(), r.passed(), tier.rtoMinutes(), note, staff);
        changes.logChange(staff, "RESTORE_DRILL", r.id().toString(), "Recorded a restore drill (" + (r.passed() ? "passed" : "failed") + ", " + Duration.between(r.startedAt(), r.finishedAt()).toMinutes() + " minutes)", now);
        return drillView(store.findDrill(r.id()).orElseThrow());
    }

    @Transactional
    public PitrView recordPitr(PitrRequest r) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        if (r.earliestRestorePoint() == null || r.earliestRestorePoint().isAfter(now.plus(Duration.ofMinutes(5)))) {
            throw invalid("earliestRestorePoint", "Enter the earliest moment the database can be restored to (not in the future).");
        }
        if (r.archiveLagMinutes() == null || r.archiveLagMinutes() < 0 || r.archiveLagMinutes() > 100000) {
            throw invalid("archiveLagMinutes", "Enter how many minutes the log archive is behind (0 or more).");
        }
        store.savePitr(r.earliestRestorePoint(), r.archiveLagMinutes(), staff, now);
        changes.logChange(staff, "PITR_STATUS", "pitr", "Recorded the recovery window: back to " + r.earliestRestorePoint() + ", " + r.archiveLagMinutes() + " minutes behind", now);
        Map<String, Setting> settings = store.settings().stream().collect(Collectors.toMap(Setting::code, Function.identity()));
        return new PitrView(num(settings, "pitr_enabled") == 1, num(settings, "pitr_retention_days"), r.earliestRestorePoint(), r.archiveLagMinutes(), now);
    }

    /** What a CI run or an operator measured; each item is one budget's number. Replays of an item id are ignored. */
    @Transactional
    public int recordMeasurements(MeasurementsRequest r) {
        access.require(MANAGE);
        UUID staff = access.requireUserId();
        Instant now = clock.instant();
        String source = r.source() == null ? "" : r.source();
        if (!source.equals("CI") && !source.equals("MANUAL")) {
            throw invalid("source", "Choose CI or manual.");
        }
        String build = r.buildRef() == null || r.buildRef().isBlank() ? null : r.buildRef().trim();
        if (build != null && build.length() > 60) {
            throw invalid("buildRef", "Keep the build reference to 60 characters.");
        }
        if (r.items() == null || r.items().isEmpty() || r.items().size() > 20) {
            throw invalid("items", "Send 1 to 20 measurements.");
        }
        List<String> codes = store.budgets().stream().map(Budget::code).toList();
        int saved = 0;
        for (MeasurementItem m : r.items()) {
            if (m.id() == null || m.code() == null || !codes.contains(m.code())) {
                throw invalid("items", "Each measurement needs an id and one of the budgets.");
            }
            if (m.valueMs() == null || m.valueMs() < 0 || m.valueMs() > 10_000_000) {
                throw invalid("valueMs", "Enter the time in milliseconds (0 or more).");
            }
            if (store.measurementExists(m.id())) {
                continue;
            }
            Instant at = m.measuredAt() == null ? now : m.measuredAt();
            if (at.isAfter(now.plus(Duration.ofMinutes(5)))) {
                throw invalid("measuredAt", "A measurement can't be from the future.");
            }
            store.insertMeasurement(m.id(), m.code(), m.valueMs(), build, source, at, staff);
            saved++;
        }
        if (saved > 0) {
            changes.logChange(staff, "PERF_MEASUREMENT", build == null ? "manual" : build, "Recorded " + saved + " performance measurement" + (saved == 1 ? "" : "s") + " (" + source + ")", now);
        }
        return saved;
    }

    private static MarunthagamException invalid(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "RELIABILITY_INVALID", message).setProperty("field", field);
    }
}
