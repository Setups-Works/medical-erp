package com.setupsworks.marunthagam.modules.reporting.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The finance ledger lists (PTY-06, /finance/ledgers/customers and /suppliers): how many parties one request works
 * through. Each party's balance is worked out from its documents, so the list is bounded. Builder's choice, confidence C.
 *
 * @param scanLimit  most parties looked at; a business with more says the list is cut short
 * @param maxPageSize largest page a client may ask for
 */
@ConfigurationProperties("meno.reporting.balances")
public record PartyBalancesProperties(@DefaultValue("2000") int scanLimit, @DefaultValue("100") int maxPageSize) {
}
