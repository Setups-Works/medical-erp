package com.setupsworks.marunthagam.modules.tenancy.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** OMN-01. The page's address name is appended to {@code linkBase}. */
@ConfigurationProperties("meno.tenancy.store-page")
public record StorePageProperties(@DefaultValue("http://localhost:3000/store/?s=") String linkBase) {
}
