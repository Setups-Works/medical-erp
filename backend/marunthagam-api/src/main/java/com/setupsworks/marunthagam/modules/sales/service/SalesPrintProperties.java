package com.setupsworks.marunthagam.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code webAddress}: where a customer opens the page that verifies a printed bill. The phone app has no web address of its own. */
@ConfigurationProperties("meno.sales.print")
record SalesPrintProperties(String webAddress) {
}
