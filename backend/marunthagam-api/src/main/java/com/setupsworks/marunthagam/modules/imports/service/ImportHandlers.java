package com.setupsworks.marunthagam.modules.imports.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;

import org.springframework.stereotype.Component;

/** Every {@link ImportHandler} bean by type code, in the order Spring found them (sorted by label for display). */
@Component
class ImportHandlers {

    private final Map<String, ImportHandler> byType = new LinkedHashMap<>();

    ImportHandlers(List<ImportHandler> handlers) {
        for (ImportHandler h : handlers) {
            if (byType.putIfAbsent(h.type(), h) != null) {
                throw new IllegalStateException("Two import handlers for type " + h.type());
            }
        }
    }

    Optional<ImportHandler> find(String type) {
        return Optional.ofNullable(type == null ? null : byType.get(type));
    }

    List<ImportHandler> all() {
        return byType.values().stream().sorted(java.util.Comparator.comparing(ImportHandler::label)).toList();
    }
}
