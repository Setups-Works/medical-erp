package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryRider;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryShift;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryVehicle;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryZone;
import com.setupsworks.marunthagam.modules.sales.domain.FleetRecord;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetRiderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetShiftRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetVehicleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.FleetZoneRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.FleetVehicleKindResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RiderPerformanceResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.FleetMapper;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryRiderRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryShiftRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryVehicleKindRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryVehicleRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryZoneRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryZoneRepository.ZonePincode;
import com.setupsworks.marunthagam.modules.sales.repository.FleetRecordRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fleet (DLV-03, /delivery/fleet): riders with their vehicle and shift, vehicles, shifts, delivery areas with their charge, and
 * how each rider did. Nothing here is deleted, only switched off, so old orders keep their names.
 */
@Service
public class DeliveryFleetService {

    public static final String VIEW = "sales.fleet.view";
    public static final String MANAGE = "sales.fleet.manage";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int MAX_DAYS = 366;

    private final DeliveryRiderRepository riders;
    private final DeliveryVehicleRepository vehicles;
    private final DeliveryShiftRepository shifts;
    private final DeliveryZoneRepository zones;
    private final DeliveryVehicleKindRepository kinds;
    private final FleetMapper mapper;
    private final PermissionChecker permissions;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final Clock clock;

    DeliveryFleetService(DeliveryRiderRepository riders, DeliveryVehicleRepository vehicles, DeliveryShiftRepository shifts,
            DeliveryZoneRepository zones, DeliveryVehicleKindRepository kinds, FleetMapper mapper, PermissionChecker permissions,
            BranchDirectory branches, BranchAccess branchAccess, AuditRecorder audit, Clock clock) {
        this.riders = riders;
        this.vehicles = vehicles;
        this.shifts = shifts;
        this.zones = zones;
        this.kinds = kinds;
        this.mapper = mapper;
        this.permissions = permissions;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.clock = clock;
    }

    /** With no branch chosen only the branches and the kinds of vehicle come back. */
    @Transactional(readOnly = true)
    public FleetResponse fleet(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        var choices = branches.branches(tenantId).stream().filter(b -> mine.contains(b.id()))
                .map(b -> new DeliveryBranchResponse(b.id(), b.name())).toList();
        List<FleetVehicleKindResponse> choice = kinds.findAllByOrderBySortOrder().stream().map(mapper::toKind).toList();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        boolean manage = permissions.has(MANAGE);
        if (branchId == null) {
            return new FleetResponse(choices, choice, List.of(), List.of(), List.of(), List.of(), today, manage);
        }
        requireBranch(tenantId, branchId);
        List<DeliveryShift> hours = shifts.findByBranch(tenantId, branchId);
        Map<UUID, DeliveryShift> running = hours.stream().filter(DeliveryShift::isActive)
                .collect(Collectors.toMap(DeliveryShift::getId, Function.identity()));
        Map<UUID, List<String>> pincodes = zones.findPincodes(tenantId, branchId).stream()
                .collect(Collectors.groupingBy(ZonePincode::getZoneId, Collectors.mapping(ZonePincode::getPincode, Collectors.toList())));
        return new FleetResponse(choices, choice,
                riders.findByBranch(tenantId, branchId).stream()
                        .map(r -> mapper.toRider(r, ShiftClock.onShift(running.get(r.getShiftId()), clock))).toList(),
                vehicles.findByBranch(tenantId, branchId).stream().map(mapper::toVehicle).toList(),
                hours.stream().map(mapper::toShift).toList(),
                zones.findByBranch(tenantId, branchId).stream()
                        .map(z -> mapper.toZone(z, pincodes.getOrDefault(z.getId(), List.of()))).toList(),
                today, manage);
    }

    /** What each rider did between two days. A trip that failed counts against the rider who made it. */
    @Transactional(readOnly = true)
    public List<RiderPerformanceResponse> performance(UUID branchId, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_FLEET_PERIOD", "Choose up to one year, with the first day before the last.");
        }
        return riders.findPerformance(tenantId, branchId, from.atStartOfDay(ZONE).toInstant(), to.plusDays(1).atStartOfDay(ZONE).toInstant())
                .stream().map(mapper::toPerformance).toList();
    }

    @Transactional
    public void addVehicle(UUID branchId, FleetVehicleRequest in) {
        requireKind(in.kind());
        save(vehicles, new DeliveryVehicle(tenant(branchId), branchId, by(), clock.instant()), in);
    }

    @Transactional
    public void updateVehicle(UUID id, FleetVehicleRequest in, long version) {
        requireKind(in.kind());
        save(vehicles, existing(vehicles, id, version), in);
    }

    private void requireKind(String kind) {
        if (!kinds.existsByCode(kind)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_FLEET_KIND", "Choose the kind of vehicle from the list.");
        }
    }

    private void save(DeliveryVehicleRepository to, DeliveryVehicle vehicle, FleetVehicleRequest in) {
        String registration = in.registrationNo() == null ? "" : in.registrationNo().replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        vehicle.set(in.kind(), registration.isEmpty() ? null : registration, in.insuranceUntil(), in.pollutionUntil());
        write(to, vehicle, "vehicle", in.name(), in.active(), "A vehicle with this name or registration number already exists.");
    }

    @Transactional
    public void addShift(UUID branchId, FleetShiftRequest in) {
        requireHours(in);
        save(shifts, new DeliveryShift(tenant(branchId), branchId, by(), clock.instant()), in);
    }

    @Transactional
    public void updateShift(UUID id, FleetShiftRequest in, long version) {
        requireHours(in);
        save(shifts, existing(shifts, id, version), in);
    }

    private static void requireHours(FleetShiftRequest in) {
        if (in.startsAt().equals(in.endsAt())) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_FLEET_SHIFT_TIMES", "The shift must end at another time than it starts.");
        }
    }

    private void save(DeliveryShiftRepository to, DeliveryShift shift, FleetShiftRequest in) {
        shift.set(LocalTime.parse(in.startsAt()), LocalTime.parse(in.endsAt()), in.days().stream().distinct().sorted().toList());
        write(to, shift, "shift", in.name(), in.active(), "A shift with this name already exists.");
    }

    @Transactional
    public void addZone(UUID branchId, FleetZoneRequest in) {
        save(zones, new DeliveryZone(tenant(branchId), branchId, by(), clock.instant()), in);
    }

    @Transactional
    public void updateZone(UUID id, FleetZoneRequest in, long version) {
        save(zones, existing(zones, id, version), in);
    }

    private void save(DeliveryZoneRepository to, DeliveryZone zone, FleetZoneRequest in) {
        BigDecimal free = in.freeFrom() == null ? null : new BigDecimal(in.freeFrom());
        zone.set(new BigDecimal(in.charge()), free == null || free.signum() == 0 ? null : free);
        write(to, zone, "delivery area", in.name(), in.active(), "A delivery area with this name already exists.");
        to.removePincodes(zone.getTenantId(), zone.getId());
        for (String pincode : new LinkedHashSet<>(in.pincodes())) {
            if (to.addPincode(zone.getTenantId(), zone.getId(), pincode) == 0) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_FLEET_PINCODE_TAKEN",
                        "PIN code " + pincode + " already belongs to another delivery area.");
            }
        }
    }

    @Transactional
    public void addRider(UUID branchId, FleetRiderRequest in) {
        save(riders, new DeliveryRider(tenant(branchId), branchId, by(), clock.instant()), in);
    }

    @Transactional
    public void updateRider(UUID id, FleetRiderRequest in, long version) {
        save(riders, existing(riders, id, version), in);
    }

    private void save(DeliveryRiderRepository to, DeliveryRider rider, FleetRiderRequest in) {
        if (in.vehicleId() != null && !vehicles.existsByTenantIdAndBranchIdAndId(rider.getTenantId(), rider.getBranchId(), in.vehicleId())) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_FLEET_VEHICLE", "Choose a vehicle of this branch.");
        }
        if (in.shiftId() != null && !shifts.existsByTenantIdAndBranchIdAndId(rider.getTenantId(), rider.getBranchId(), in.shiftId())) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_FLEET_SHIFT", "Choose a shift of this branch.");
        }
        rider.set(in.phone(), in.vehicleId(), in.shiftId(), in.licenceUntil());
        write(to, rider, "rider", in.name(), in.active(), "A rider with this mobile number already exists.");
    }

    // ---------------------------------------------------------------- helpers

    /** The tenant, once it is sure that the user may work in the branch. */
    private UUID tenant(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        return tenantId;
    }

    private static UUID by() {
        return TenantContext.userId().orElse(null);
    }

    private <T extends FleetRecord> T existing(FleetRecordRepository<T> from, UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        T record = from.findByTenantIdAndId(tenantId, id).orElseThrow(DeliveryFleetService::notFound);
        requireBranch(tenantId, record.getBranchId());
        if (record.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return record;
    }

    /** {@code active} null: in use. {@code taken}: the answer when the name, registration or mobile number is not free. */
    private <T extends FleetRecord> void write(FleetRecordRepository<T> to, T record, String word, String name, Boolean active,
            String taken) {
        boolean added = record.isNew();
        record.rename(name.trim(), active == null || active, by(), clock.instant());
        try {
            if (added) {
                to.save(record);
            }
            to.flush();
        } catch (DataIntegrityViolationException e) {
            String index = String.valueOf(e.getMostSpecificCause().getMessage());
            if (index.contains("ux_delivery_") || index.contains("uq_delivery_rider_phone")) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_FLEET_TAKEN", taken);
            }
            throw e;
        }
        audit.record(AuditEvent.of(added ? AuditAction.CREATE : AuditAction.UPDATE, AuditEntity.DELIVERY_ORDER, record.getId(),
                (added ? "Added the " : "Changed the ") + word + " " + record.getName()));
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private void requireBranch(UUID tenantId, UUID branchId) {
        if (branchId == null || !mine(tenantId).contains(branchId)) {
            throw notFound();
        }
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_FLEET_NOT_FOUND", "That fleet record was not found.");
    }
}
