package com.setupsworks.marunthagam.modules.assistant.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** AIA-04: one allowlisted, typed, read-only tool. Tenant and branch come from the request, never from the model's arguments. */
interface AssistantTool {

    /** A table of the figures, shown as a card; numbers are the service's, not the model's. */
    record Card(String tool, String title, List<String> columns, List<List<String>> rows) {
    }

    /** Bad arguments: told back to the model once; nothing is run. */
    class BadArgument extends RuntimeException {

        BadArgument(String message) {
            super(message);
        }
    }

    String name();

    String description();

    /** The permission of the screen that shows the same data; without it the tool isn't offered or run. */
    String permission();

    Map<String, Object> parameters();

    Card run(UUID tenantId, UUID branchId, Map<String, Object> arguments);

    /** Whether the business has what the tool needs switched on. */
    default boolean offered(UUID tenantId) {
        return true;
    }

    /** False for a tool that calls a provider and opens its own short transactions. */
    default boolean transactional() {
        return true;
    }
}
