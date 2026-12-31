package com.setupsworks.marunthagam.modules.party.service;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Party self-registration links (PTY-33). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): configuration, not code.
 *
 * @param ttl      how long a link works after it is made
 * @param linkBase the web page the link opens; the token is appended
 * @param pageSize links per page of the staff list
 */
@ConfigurationProperties("meno.party.registration")
public record PartyRegistrationProperties(@DefaultValue("14d") Duration ttl,
        @DefaultValue("http://localhost:3000/register/?token=") String linkBase, @DefaultValue("25") int pageSize) {
}
