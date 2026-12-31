package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;

/** How the medicine services tidy typed text, word shared errors and describe a medicine in the audit log. */
final class ItemTexts {

    private static final int MIN_SEARCH = 2;

    private ItemTexts() {
    }

    /** Trimmed, blank = not set. */
    static String text(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** A decimal string the request already checked; blank = not set. */
    static BigDecimal number(String s) {
        String text = text(s);
        return text == null ? null : new BigDecimal(text);
    }

    /** The search text tidied (spaces collapsed), null when empty; under 2 letters is refused. */
    static String search(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String search = SearchText.tidy(q);
        if (search.length() < MIN_SEARCH) {
            throw searchTooShort();
        }
        return search;
    }

    /** What the audit log shows: the manufacturer by name, the pack quantity as plain text. */
    static Map<String, Object> auditValues(ItemDetails v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", v.code());
        m.put("name", v.name());
        m.put("printName", v.printName());
        m.put("brand", v.brand());
        m.put("genericName", v.genericName());
        m.put("composition", v.composition());
        m.put("manufacturer", v.manufacturer() == null ? null : v.manufacturer().getName());
        m.put("marketedBy", v.marketedBy());
        m.put("dosageForm", v.dosageForm());
        m.put("packType", v.packType());
        m.put("packQuantity", v.packQuantity() == null ? null : v.packQuantity().stripTrailingZeros().toPlainString());
        m.put("packLabel", v.packLabel());
        m.put("schedule", v.schedule());
        m.put("rxRequired", v.rxRequired());
        m.put("hsnCode", v.hsnCode());
        m.put("active", v.active());
        return m;
    }

    static Map<String, Object> auditValues(ItemGroups g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("category", g.category() == null ? null : g.category().getName());
        m.put("therapeuticClass", g.therapeuticClass() == null ? null : g.therapeuticClass().getName());
        m.put("packUnit", g.packUnit() == null ? null : g.packUnit().getCode());
        return m;
    }

    static MarunthagamException searchTooShort() {
        return new MarunthagamException(ErrorKind.INVALID, "CATALOG_SEARCH_TOO_SHORT",
                "Type at least " + MIN_SEARCH + " letters to search.");
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }

    static MarunthagamException changedByOther() {
        return new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this medicine just now. Reload to see the latest and try again.");
    }

    static MarunthagamException codeTaken() {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_ITEM_CODE_TAKEN",
                ItemFieldRules.CODE_TAKEN_MESSAGE);
    }

    static MarunthagamException scheduleUnknown() {
        return new MarunthagamException(ErrorKind.INVALID, "CATALOG_SCHEDULE_UNKNOWN",
                ItemFieldRules.SCHEDULE_UNKNOWN_MESSAGE);
    }

    static MarunthagamException packQuantityInvalid() {
        return new MarunthagamException(ErrorKind.INVALID, "CATALOG_PACK_QUANTITY_INVALID",
                ItemFieldRules.PACK_QUANTITY_INVALID_MESSAGE);
    }
}
