package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.catalog.api.ItemMatching;
import com.setupsworks.marunthagam.modules.catalog.domain.Barcode;
import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateItemRequest;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ItemMatching}. Adding goes through Add medicine, so its rules and audit apply. */
@Service
class ItemMatchService implements ItemMatching {

    private final BarcodeRepository barcodes;
    private final ItemRepository items;
    private final ItemAddService adds;
    private final PermissionChecker permissions;

    ItemMatchService(BarcodeRepository barcodes, ItemRepository items, ItemAddService adds,
            PermissionChecker permissions) {
        this.barcodes = barcodes;
        this.items = items;
        this.adds = adds;
        this.permissions = permissions;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Match> match(UUID tenantId, Foreign f) {
        List<UUID> byCode = f.barcodes().isEmpty() ? List.of() : barcodes.findActiveItemIds(tenantId,
                f.barcodes().stream().map(c -> c.toLowerCase(Locale.ROOT)).toList());
        if (!byCode.isEmpty()) {
            return byCode.size() == 1 ? Optional.of(new Match(byCode.get(0), "BARCODE")) : Optional.empty();
        }
        List<Item> byName = items.findActiveByName(tenantId, f.name()).stream()
                .filter(i -> orEmpty(i.getPackLabel()).equalsIgnoreCase(orEmpty(f.packLabel())) && sameMaker(i, f))
                .toList();
        return byName.size() == 1 ? Optional.of(new Match(byName.get(0).getId(), "NAME")) : Optional.empty();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<String>> barcodes(UUID tenantId, Collection<UUID> itemIds) {
        return itemIds.isEmpty() ? new HashMap<>()
                : barcodes.findPrintedByMakers(tenantId, itemIds, BarcodeRules.INTERNAL).stream()
                        .collect(Collectors.groupingBy(b -> b.getItem().getId(),
                                Collectors.mapping(Barcode::getCode, Collectors.toList())));
    }

    /** Called by other modules, which have no controller of this module in front of them: so the check is here. */
    @Override
    public UUID add(Foreign f) {
        permissions.require("catalog.item.manage");
        return adds.create(new CreateItemRequest(null, f.name(), null, null, f.genericName(), f.composition(),
                f.manufacturerName(), null, null, null, null, f.packLabel(), null, null, f.hsnCode(), true, null, null,
                null, null, null, null, null, null, null, null, null, false, null, null, true, true, null,
                f.barcodes(), false, null, null)).item().id();
    }

    /** A missing manufacturer on either side doesn't rule a medicine out; a different one does. */
    private static boolean sameMaker(Item item, Foreign f) {
        return item.getManufacturer() == null || f.manufacturerName() == null
                || item.getManufacturer().getName().equalsIgnoreCase(f.manufacturerName());
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
