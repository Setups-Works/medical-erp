package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.modules.accounting.domain.AssetDepreciation;
import com.setupsworks.marunthagam.modules.accounting.domain.DepreciationSchedule;
import com.setupsworks.marunthagam.modules.accounting.domain.FixedAsset;
import com.setupsworks.marunthagam.modules.accounting.dto.request.FixedAssetRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.FixedAssetResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.FinanceRegisterMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.AssetDepreciationRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.FixedAssetRepository;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fixed assets and their yearly depreciation, April to March, the first year by days held (ACX-04). */
@Service
public class FixedAssetService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int NAME_MAX = 120;
    private static final Set<String> METHODS = Set.of("SLM", "WDV");
    /** Each is also the system ledger it is posted to. */
    private static final Set<String> CLASSES = Set.of("FURNITURE", "COMPUTERS", "COLD_STORAGE");

    private final FixedAssetRepository assets;
    private final AssetDepreciationRepository depreciations;
    private final RegisterPoster books;
    private final FinanceRegisterMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    FixedAssetService(FixedAssetRepository assets, AssetDepreciationRepository depreciations, RegisterPoster books,
            FinanceRegisterMapper mapper, AuditRecorder audit, Clock clock) {
        this.assets = assets;
        this.depreciations = depreciations;
        this.books = books;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<FixedAssetResponse> list() {
        return all(TenantContext.requireTenantId());
    }

    private List<FixedAssetResponse> all(UUID tenantId) {
        Map<UUID, List<AssetDepreciation>> booked = depreciations.findByTenantId(tenantId).stream()
                .collect(Collectors.groupingBy(AssetDepreciation::getAssetId));
        return assets.findByTenantIdOrderByPurchaseDateDescNameAsc(tenantId).stream()
                .map(a -> response(a, booked.getOrDefault(a.getId(), List.of()))).toList();
    }

    private FixedAssetResponse response(FixedAsset asset, List<AssetDepreciation> booked) {
        Set<Integer> years = years(booked);
        BigDecimal charged = Decimals.sum(booked.stream().map(AssetDepreciation::getAmount).toList());
        return mapper.toAsset(asset, asset.getCost().subtract(charged), DepreciationSchedule.of(asset).stream()
                .map(y -> mapper.toYear(y, years.contains(y.year()))).toList());
    }

    private static Set<Integer> years(List<AssetDepreciation> booked) {
        return booked.stream().map(AssetDepreciation::getYear).collect(Collectors.toSet());
    }

    /** Records the asset and its purchase voucher (Dr asset, Cr cash or bank). Repeating the same id changes nothing. */
    @Transactional
    public List<FixedAssetResponse> add(FixedAssetRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        check(r);
        if (!assets.existsByTenantIdAndId(tenantId, r.id())) {
            FixedAsset asset = assets.saveAndFlush(new FixedAsset(r.id(), tenantId, r.name().trim(), r.assetClass(),
                    r.purchaseDate(), RegisterPoster.kept(r.cost()), RegisterPoster.kept(r.salvage()), r.method(),
                    RegisterPoster.kept(r.ratePct()), r.paidFrom(), TenantContext.userId().orElse(null),
                    clock.instant()));
            books.post(tenantId, "ASSET_PURCHASE", asset.getPurchaseDate(), asset.getId(),
                    "Purchase of " + asset.getName(),
                    List.of(books.debit(tenantId, asset.getAssetClass(), asset.getCost()),
                            books.credit(tenantId, asset.getPaidFrom(), asset.getCost())));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FIXED_ASSET, r.id().toString(),
                    "Added asset " + asset.getName()));
        }
        return all(tenantId);
    }

    private void check(FixedAssetRequest r) {
        boolean good = r.id() != null && RegisterPoster.isText(r.name(), NAME_MAX) && r.purchaseDate() != null
                && !r.purchaseDate().isAfter(today()) && RegisterPoster.isPositive(r.cost()) && r.salvage() != null
                && r.salvage().signum() >= 0 && r.salvage().compareTo(r.cost()) < 0
                && RegisterPoster.isRate(r.ratePct()) && r.method() != null && METHODS.contains(r.method())
                && r.assetClass() != null && CLASSES.contains(r.assetClass()) && r.paidFrom() != null
                && RegisterPoster.MONEY.contains(r.paidFrom());
        if (!good) {
            throw invalid("Check the name, date, cost, salvage value (below cost), method and rate.");
        }
    }

    /** Books the earliest unbooked year, once that year has ended. */
    @Transactional
    public List<FixedAssetResponse> depreciate(UUID id, int year) {
        UUID tenantId = TenantContext.requireTenantId();
        FixedAsset asset = assets.findForUpdate(tenantId, id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_ASSET_NOT_FOUND", "We couldn’t find that asset."));
        Set<Integer> booked = years(depreciations.findByTenantIdAndAssetId(tenantId, id));
        List<DepreciationSchedule.Year> schedule = DepreciationSchedule.of(asset);
        DepreciationSchedule.Year next = schedule.stream().filter(y -> !booked.contains(y.year())).findFirst()
                .orElseThrow(() -> invalid("Nothing is left to depreciate."));
        if (next.year() != year) {
            if (booked.contains(year) && schedule.stream().anyMatch(y -> y.year() == year)) {
                return all(tenantId);
            }
            throw invalid("Book the earlier year first.");
        }
        if (next.lastDay().isAfter(today())) {
            throw invalid("That financial year has not ended yet.");
        }
        AssetDepreciation row = depreciations.saveAndFlush(new AssetDepreciation(tenantId, id, year, next.charge(),
                TenantContext.userId().orElse(null), clock.instant()));
        books.post(tenantId, "DEPRECIATION", next.lastDay(), row.getId(), "Depreciation on " + asset.getName(),
                List.of(books.debit(tenantId, "DEPRECIATION", next.charge()),
                        books.credit(tenantId, asset.getAssetClass(), next.charge())));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FIXED_ASSET, id.toString(),
                "Booked depreciation for " + asset.getName()));
        return all(tenantId);
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private static MarunthagamException invalid(String message) {
        return AccountingErrors.invalid("ACCOUNTING_ASSET_INVALID", message);
    }
}
