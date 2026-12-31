package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.DrugReference;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.pricing.api.DiscountLimit;
import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts;
import com.setupsworks.marunthagam.modules.sales.domain.SellerTax;
import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineCatalogueChangesRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OfflineHeldPartRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineCatalogueChangesResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineCatalogueResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineItemResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineOptionResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflinePartResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OfflineSaltPairResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.OfflineCatalogueMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sync.api.OfflineBills;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.modules.tenancy.api.TenantFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * The read-only copy of one branch's counter that the desktop app keeps to bill when the server can't be reached
 * (DSK-02, POS-15). It carries the settings and limits of the person asking, the medicines with sellable stock and what
 * would stop each one from being sold offline. It writes nothing but the computer's last-synced time. It holds no patient
 * or cost data; customers and recent bills travel separately ({@link OfflineExtrasService}).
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

    private final PosBillService posBills;
    private final OfflineCatalogueMapper mapper;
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
    private final int parts;
    private final ObjectMapper json;
    private final OfflineExtrasService extras;

    OfflineCatalogueService(PosBillService posBills, OfflineCatalogueMapper mapper, BillingItems items, SaleStock stock, StockReservations reservations,
            TaxRateDirectory taxRates, DiscountLimit discounts, DispensingFacts facts, DrugReference reference,
            OfflineBills devices, SellerTaxes sellerTax, SettingsFacade settings, LookupLists lookups, TenantFacade tenants, PermissionChecker permissions, Clock clock,
            @Value("${meno.sync.offline-catalogue-max-batches:20000}") int maxBatches,
            @Value("${meno.sync.offline-catalogue-refresh-seconds:300}") int refreshSeconds,
            @Value("${meno.sync.offline-catalogue-max-age-hours:72}") int maxAgeHours,
            @Value("${meno.sync.offline-catalogue-parts:256}") int parts, ObjectMapper json, OfflineExtrasService extras) {
        this.extras = extras;
        this.posBills = posBills;
        this.mapper = mapper;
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
        this.parts = parts;
        this.json = json;
    }

    /** {@code deviceId}: the registered computer; its branch wins over {@code branchId}, since its bills must be of it. */
    @Transactional
    public OfflineCatalogueResponse catalogue(UUID deviceId, UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID wanted = deviceId == null ? branchId : devices.syncedBranch(deviceId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "SYNC_DEVICE_NOT_FOUND", "This computer is not registered, or it has been retired."));
        List<BranchSummary> usable = posBills.usableBranches(tenantId);
        BranchSummary branch = usable.stream().filter(b -> wanted == null ? usable.size() == 1 : b.id().equals(wanted))
                .findFirst().orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_POS_BRANCH_NOT_FOUND",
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
        List<OfflineItemResponse> out = new ArrayList<>();
        for (BillingItems.Item i : sold) {
            TaxRateDirectory.Rate rate = i.hsnCode() == null ? null
                    : rates.computeIfAbsent(i.hsnCode(), h -> taxRates.forHsn(h, today)).orElse(null);
            String block = prescription.contains(i.id()) ? PRESCRIPTION : register.contains(i.id()) ? REGISTER
                    : rate == null ? NO_TAX_RATE : null;
            out.add(new OfflineItemResponse(i.id(), i.code(), i.name(), i.genericName(), i.composition(), i.manufacturerName(), i.packLabel(),
                    SalesText.plain(i.unitsPerPack()), i.hsnCode(), i.schedule(), i.discontinued(),
                    barcodes.getOrDefault(i.id(), List.of()), salts.getOrDefault(i.id(), List.of()),
                    SalesText.plain(limits.get(i.id())), rate == null ? null : SalesText.plain(seller.rate(rate.rate())),
                    rate == null || rate.cess() == null ? "0" : SalesText.plain(seller.rate(rate.cess())),
                    rate == null ? null : rate.validTo(), block,
                    reserved ? SalesText.plain(reservations.reservedQty(tenantId, branch.id(), i.id())) : "0",
                    batches.get(i.id()).stream().map(mapper::toBatch).toList()));
        }

        String safety = settings.option("compliance.safety_warnings");
        List<OfflineSaltPairResponse> interactions = "OFF".equals(safety) ? List.of()
                : reference.cachedInteractions(salts.values().stream().flatMap(List::stream).collect(Collectors.toSet())).stream()
                        .map(mapper::toSaltPair).toList();
        return new OfflineCatalogueResponse(now, today, tenantId, TenantContext.userId().orElse(null), branch.id(), branch.name(),
                settings.flag("pricing.mrp_inclusive"), settings.flag("pricing.round_grand_total"), settings.flag("pricing.loose_sale"),
                settings.flag("stock.fefo_default"), permissions.has(PosBillService.FEFO_OVERRIDE), blockDays, safety,
                "OFF".equals(safety) || "BILLER".equals(safety) || permissions.has(PosBillService.CONFIRM_SAFETY),
                refreshSeconds, maxAgeHours,
                options("pos_tender").stream().filter(o -> !ONLINE_ONLY_TENDERS.contains(o.code())).toList(),
                options("gender"), out, interactions, truncated, settings.text("invoice.upi_id"),
                tenants.displayName(tenantId).orElse(null));
    }

    /**
     * The same copy, but only the parts the computer doesn't already have (ADR-0033). Nothing is remembered here: the
     * computer says which hash it holds for each part, so a lost or repeated answer can't put the two out of step.
     */
    @Transactional
    public OfflineCatalogueChangesResponse changes(OfflineCatalogueChangesRequest in) {
        OfflineCatalogueResponse all = catalogue(in.deviceId(), in.branchId());
        Map<Integer, String> held = in.parts().stream().collect(Collectors.toMap(OfflineHeldPartRequest::no, OfflineHeldPartRequest::hash, (a, b) -> b));
        Map<Integer, List<OfflineItemResponse>> byPart = new java.util.TreeMap<>();
        all.items().stream().sorted(java.util.Comparator.comparing(OfflineItemResponse::id))
                .forEach(i -> byPart.computeIfAbsent(Math.floorMod(i.id().hashCode(), parts), p -> new ArrayList<>()).add(i));
        List<OfflinePartResponse> changed = new ArrayList<>();
        byPart.forEach((no, medicines) -> {
            String hash = hash(medicines);
            if (!hash.equals(held.get(no))) {
                changed.add(new OfflinePartResponse(no, hash, medicines));
            }
        });
        held.keySet().stream().filter(no -> !byPart.containsKey(no)).sorted().forEach(no -> changed.add(new OfflinePartResponse(no, "", List.of())));
        return new OfflineCatalogueChangesResponse(all.withoutItems(), changed, in.customersHash() == null || in.returnsHash() == null ? null
                : extras.extras(in.deviceId(), all.branchId(), maxAgeHours,
                        options("pos_tender").stream().filter(o -> "CREDIT".equals(o.code())).findFirst().orElse(null), new OfflineExtrasService.Held(in.customersHash(), in.returnsHash()), this::hash));
    }

    private String hash(Object medicines) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(json.writeValueAsBytes(medicines));
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(digest, 16));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<OfflineOptionResponse> options(String list) {
        return lookups.options(list).stream().map(mapper::toOption).toList();
    }
}
