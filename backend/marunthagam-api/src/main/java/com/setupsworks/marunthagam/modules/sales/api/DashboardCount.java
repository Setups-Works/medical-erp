package com.setupsworks.marunthagam.modules.sales.api;

/** One bar of a dashboard count: a status or stage {@code code}, its {@code label} for people, and how many. */
public record DashboardCount(String code, String label, long count) {
}
