/**
 * Medicine master (CAT-01…): items, manufacturers and their lookups. The Medicine list (/masters/items) reads it;
 * the Edit medicine page (/masters/items/[id]/edit) and later
 * the Add medicine page (/masters/items/new) write it.
 */
@org.springframework.modulith.ApplicationModule(id = "catalog", allowedDependencies = { "audit::api", "tenancy::api", "imports::api", "integrations::api", "party::api", "files::api" })
package com.setupsworks.marunthagam.modules.catalog;
