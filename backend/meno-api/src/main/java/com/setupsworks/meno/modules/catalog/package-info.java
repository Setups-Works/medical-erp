/**
 * Medicine master (CAT-01…): items, manufacturers and their lookups. The Medicine list (/masters/items) reads it;
 * the Add medicine page (/masters/items/new) writes it.
 */
@org.springframework.modulith.ApplicationModule(id = "catalog", allowedDependencies = {})
package com.setupsworks.meno.modules.catalog;
