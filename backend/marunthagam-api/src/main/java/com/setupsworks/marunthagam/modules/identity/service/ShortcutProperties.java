package com.setupsworks.marunthagam.modules.identity.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.identity.shortcuts}: how many actions one person may change (the document lists far fewer). */
@ConfigurationProperties("meno.identity.shortcuts")
public record ShortcutProperties(@DefaultValue("200") int maxPerUser) {
}
