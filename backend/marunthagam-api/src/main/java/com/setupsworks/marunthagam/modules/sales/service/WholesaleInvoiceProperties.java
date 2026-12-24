package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Wholesale invoice (WHS-15). Builder's choice, confidence C: which return reasons print in the "Less breakage / expiry return" section of the combined
 * distributor bill; every other reason prints under "Less sales return". Codes of the {@code sales_return_reason} list.
 */
@ConfigurationProperties("meno.sales.combined-bill")
public record WholesaleInvoiceProperties(@DefaultValue({ "DAMAGED", "EXPIRED" }) List<String> breakageExpiryReasons) {
}
