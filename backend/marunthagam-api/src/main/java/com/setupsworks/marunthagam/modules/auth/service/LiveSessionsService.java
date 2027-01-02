package com.setupsworks.marunthagam.modules.auth.service;

import java.time.Clock;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.auth.repository.RefreshTokenRepository;
import com.setupsworks.marunthagam.modules.notification.api.LiveSessions;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tells the notification module which phones are still signed in (MF-07). */
@Service
class LiveSessionsService implements LiveSessions {

    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;

    LiveSessionsService(RefreshTokenRepository refreshTokens, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> live(Collection<UUID> sessionIds) {
        return sessionIds.isEmpty() ? Set.of() : refreshTokens.findLiveFamilies(sessionIds, clock.instant());
    }
}
