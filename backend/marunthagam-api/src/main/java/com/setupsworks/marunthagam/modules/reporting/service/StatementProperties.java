package com.setupsworks.marunthagam.modules.reporting.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Account statements (PTY-13). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): configuration, not code.
 *
 * @param maxEntries     most ledger lines one statement may carry; a longer period is refused ("choose a shorter period")
 * @param currencyLabel  printed before amounts in the PDF (the standard PDF fonts have no rupee sign)
 * @param whatsappTemplate name of the approved WhatsApp template: parameters are party name, period, closing balance
 * @param historySize    how many past sends the page lists
 */
@ConfigurationProperties("meno.reporting.statement")
public record StatementProperties(@DefaultValue("5000") int maxEntries, @DefaultValue("Rs") String currencyLabel,
        @DefaultValue("account_statement") String whatsappTemplate, @DefaultValue("20") int historySize) {
}
