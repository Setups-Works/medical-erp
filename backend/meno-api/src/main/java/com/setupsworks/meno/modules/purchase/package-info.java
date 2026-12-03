/**
 * Purchase documents (Kamesh). Today only the read side that the supplier Purchase history (RPT-03) needs; entry,
 * posting, batches and stock movements come with the Purchase invoice pages (PUR-xx).
 */
@org.springframework.modulith.ApplicationModule(id = "purchase", allowedDependencies = {})
package com.setupsworks.meno.modules.purchase;
