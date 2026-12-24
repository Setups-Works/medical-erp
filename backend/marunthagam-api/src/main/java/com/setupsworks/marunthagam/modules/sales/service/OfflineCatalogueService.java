package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.DrugReference;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.pricing.api.DiscountLimit;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.repository.SellerTaxStore.SellerTax;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The read-only copy of one branch's counter that the desktop app keeps to bill when the server can't be reached
 * (DSK-02, POS-15). It carries the settings and limits of the person asking, the medicines with sellable stock and what
 * would stop each one from being sold offline. It writes nothing but the computer's last-synced time, and holds no
 * customer, patient or cost data.
 */
@Service
public class OfflineCatalogueService {

    /** Why a medicine can't be billed offline: its rule needs the server, or it has no GST rate. */
    static final String PRESCRIPTION = "PRESCRIPTION";
    static final String REGISTER = "REGISTER";
    static final String NO_TAX_RATE = "NO_TAX_RATE";
    /** A gift voucher's balance and a customer's credit are only known to the server. */
    private static final Set<String> ONLINE_ONLY_TENDERS = Set.of("CREDIT", "VOUCHER");
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "OfflineBatch")
    public record Batch(UUID id, String batchNo, LocalDate expiryDate, String mrp, String rate, String onHandQty) {
    }

    @Schema(name = "OfflineItem")
    public record Item(UUID id, String code, String name, String genericName, String composition,
            String manufacturerName, String packLabel, String unitsPerPack, String hsnCode, String schedule,
            boolean discontinued, List<String> barcodes, List<String> salts, String maxDiscountPct, String gstRate,
            String cessRate, LocalDate rateValidTo, String blockReason, String reservedQty, List<Batch> batches) {
    }

    @Schema(name = "OfflineOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "OfflineSaltPair")
    public record SaltPair(String salt, String otherSalt) {
    }

    @Schema(name = "OfflineCatalogue")
    public record Catalogue(Instant generatedAt, LocalDate businessDate, UUID tenantId, UUID userId, UUID branchId,
            String branchName, boolean mrpInclusive, boolean roundToRupee, boolean looseSale, boolean fefoDefault,
            boolean fefoOverride, int expiryBlockDays, String safetyMode, boolean confirmSafety, int refreshSeconds,
            int maxAgeHours, List<Option> tenders, List<Option> genders, List<Item> items, List<SaltPair> interactions,
            boolean truncated, String upiId, String upiName) {
    }

    private final PosBillService posBills;
    private final BillingItems items;
    private final SaleStock stock;
    private final StockReservations reservations;
    private final TaxRateDirectory taxRates;
    private final DiscountLimit discounts;
    private final DispensingFacts facts;
    private final DrugReference reference;
    private final OfflineBills devices;
    private final SellerTaxes sellerTax;
    private final SettingsFacade settings;
    private final LookupLists lookups;
    private final TenantFacade tenants;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final int maxBatches;
    private final int refreshSeconds;
    private final int maxAgeHours;

    OfflineCatalogueService(PosBillService posBills, BillingItems items, SaleStock stock, StockReservations reservations,
            TaxRateDirectory taxRates, DiscountLimit discounts, DispensingFacts facts, DrugReference reference,
            OfflineBills devices, SellerTaxes sellerTax, SettingsFacade settings, LookupLists lookups, TenantFacade tenants, PermissionChecker permissions, Clock clock,
            @Value("${meno.sync.offline-catalogue-max-batches:20000}") int maxBatches,
            @Value("${meno.sync.offline-catalogue-refresh-seconds:300}") int refreshSeconds,
            @Value("${meno.sync.offline-catalogue-max-age-hours:72}") int maxAgeHours) {
        this.posBills = posBills;
        this.items = items;
        this.stock = stock;
        this.reservations = reservations;
        this.taxRates = taxRates;
        this.discounts = discounts;
        this.facts = facts;
        this.reference = reference;
        this.devices = devices;
        this.sellerTax = sellerTax;
        this.settings = settings;
        this.lookups = lookups;
        this.tenants = tenants;
        this.permissions = permissions;
        this.clock = clock;
        this.maxBatches = maxBatches;
        this.refreshSeconds = refreshSeconds;
        this.maxAgeHours = maxAgeHours;
    }

    /** {@code deviceId}: the registered computer; its branch wins over {@code branchId}, since its bills must be of it. */
    @Transactional
    public Catalogue catalogue(UUID deviceId, UUID branchId) {
        permissions.require(PosBillService.CREATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID wanted = deviceId == null ? branchId : devices.syncedBranch(deviceId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "SYNC_DEVICE_NOT_FOUND", "This computer is not registered, or it has been retired."));
        List<BranchSummary> usable = posBills.usableBranches(tenantId);
        BranchSummary branch = usable.stream().filter(b -> wanted == null ? usable.size() == 1 : b.id().equals(wanted))
                .findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_POS_BRANCH_NOT_FOUND",
                        "Choose one of the branches you work at.").setProperty("field", "branchId"));

        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, INDIA);
        int blockDays = settings.number("stock.expiry_block_days");
        List<SaleStock.Batch> found = stock.allSellable(tenantId, branch.id(), today.minusDays(1).plusDays(blockDays), maxBatches + 1);
        boolean truncated = found.size() > maxBatches;
        Map<UUID, List<SaleStock.Batch>> batches = found.stream().limit(maxBatches)
                .collect(Collectors.groupingBy(SaleStock.Batch::itemId, LinkedHashMap::new, Collectors.toList()));
        List<BillingItems.Item> sold = items.find(tenantId, batches.keySet());
        List<UUID> ids = sold.stream().map(BillingItems.Item::id).toList();

        Map<UUID, List<String>> barcodes = items.barcodes(tenantId, ids);
        Map<UUID, List<String>> salts = reference.medicines(tenantId, ids).stream()
                .collect(Collectors.toMap(DrugReference.Medicine::id, DrugReference.Medicine::salts));
        Map<UUID, java.math.BigDecimal> limits = discounts.maximumPct(ids);
        Set<UUID> prescription = facts.needPrescription(ids);
        Set<UUID> register = facts.needPatientName(ids);
        boolean reserved = settings.flag("stock.reserved_blocks_sale");
        Map<String, Optional<TaxRateDirectory.Rate>> rates = new java.util.HashMap<>();

        SellerTax seller = sellerTax.ofBranch(tenantId, branch.id());
        List<Item> out = new ArrayList<>();
        for (BillingItems.Item i : sold) {
            TaxRateDirectory.Rate rate = i.hsnCode() == null ? null
                    : rates.computeIfAbsent(i.hsnCode(), h -> taxRates.forHsn(h, today)).orElse(null);
            String block = prescription.contains(i.id()) ? PRESCRIPTION : register.contains(i.id()) ? REGISTER
                    : rate == null ? NO_TAX_RATE : null;
            out.add(new Item(i.id(), i.code(), i.name(), i.genericName(), i.composition(), i.manufacturerName(), i.packLabel(),
                    PosBillService.plain(i.unitsPerPack()), i.hsnCode(), i.schedule(), i.discontinued(),
                    barcodes.getOrDefault(i.id(), List.of()), salts.getOrDefault(i.id(), List.of()),
                    PosBillService.plain(limits.get(i.id())), rate == null ? null : PosBillService.plain(seller.rate(rate.rate())),
                    rate == null || rate.cess() == null ? "0" : PosBillService.plain(seller.rate(rate.cess())),
                    rate == null ? null : rate.validTo(), block,
                    reserved ? PosBillService.plain(reservations.reservedQty(tenantId, branch.id(), i.id())) : "0",
                    batches.get(i.id()).stream().map(b -> new Batch(b.id(), b.batchNo(), b.expiryDate(),
                            PosBillService.plain(b.mrp()), PosBillService.plain(b.sellingRate() == null ? b.mrp() : b.sellingRate()),
                            PosBillService.plain(b.onHandQty()))).toList()));
        }

        String safety = settings.option("compliance.safety_warnings");
        List<SaltPair> interactions = "OFF".equals(safety) ? List.of()
                : reference.cachedInteractions(salts.values().stream().flatMap(List::stream).collect(Collectors.toSet())).stream()
                        .map(p -> new SaltPair(p.salt(), p.otherSalt())).toList();
        return new Catalogue(now, today, tenantId, TenantContext.userId().orElse(null), branch.id(), branch.name(),
                settings.flag("pricing.mrp_inclusive"), settings.flag("pricing.round_grand_total"), settings.flag("pricing.loose_sale"),
                settings.flag("stock.fefo_default"), permissions.has(PosBillService.FEFO_OVERRIDE), blockDays, safety,
                "OFF".equals(safety) || "BILLER".equals(safety) || permissions.has(PosBillService.CONFIRM_SAFETY),
                refreshSeconds, maxAgeHours,
                options("pos_tender").stream().filter(o -> !ONLINE_ONLY_TENDERS.contains(o.code())).toList(),
                options("gender"), out, interactions, truncated, settings.text("invoice.upi_id"),
                tenants.displayName(tenantId).orElse(null));
    }

    private List<Option> options(String list) {
        return lookups.options(list).stream().map(o -> new Option(o.code(), o.label())).toList();
    }
}
