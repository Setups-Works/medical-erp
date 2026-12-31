package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ScheduleOptionResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;

import org.springframework.stereotype.Component;

/** The platform's list of drug schedules, as the medicine services need it. */
@Component
class DrugScheduleList {

    private static final String LIST = "drug_schedule";

    private final LookupLists lookups;

    DrugScheduleList(LookupLists lookups) {
        this.lookups = lookups;
    }

    List<ScheduleOptionResponse> options() {
        return lookups.options(LIST).stream().map(s -> new ScheduleOptionResponse(s.code(), s.label())).toList();
    }

    boolean contains(String code) {
        return lookups.contains(LIST, code);
    }

    /** Code to label, to read once for a whole page. */
    Map<String, String> labels() {
        return lookups.options(LIST).stream()
                .collect(Collectors.toMap(LookupLists.LookupItem::code, LookupLists.LookupItem::label));
    }

    /** The label, the code itself when it is no longer on the list, null for none. */
    static String label(Map<String, String> labels, String code) {
        return code == null ? null : labels.getOrDefault(code, code);
    }

    String label(String code) {
        return code == null ? null : label(labels(), code);
    }
}
