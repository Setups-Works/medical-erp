package com.setupsworks.meno.modules.returns.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The last day a credit note may still reduce output tax: this day and month after the financial year of the sale
 * ends (CGST section 34(2), R-08: 30 November). Configuration, because the date has been moved by law before.
 */
@ConfigurationProperties("meno.returns.credit-note-tax-cutoff")
public record ReturnPostingProperties(@DefaultValue("11") int month, @DefaultValue("30") int day) {
}
