/**
 * Purchase documents (Kamesh). Today the read side the supplier Purchase history (RPT-03) needs, the supplier price list (PTY-11) and purchase orders (PUR-01) and goods received notes (PUR-03); entry,
 * posting, batches and stock movements come with the Purchase invoice pages (PUR-xx).
 */
@org.springframework.modulith.ApplicationModule(id = "purchase", allowedDependencies = { "approval::api", "audit::api", "catalog::api", "files::api", "identity::api", "inventory::api", "notification::api", "party::api",
        "tenancy::api" })
package com.setupsworks.marunthagam.modules.purchase;
