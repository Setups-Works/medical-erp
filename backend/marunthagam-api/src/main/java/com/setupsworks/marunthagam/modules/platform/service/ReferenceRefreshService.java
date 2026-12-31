package com.setupsworks.marunthagam.modules.platform.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;

import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Weekly refresh of the public reference lists (PLT-22). A file that hasn't changed is skipped; a changed one goes
 * through the same checks as an upload, so a short or broken file is refused, recorded, and today's list stays.
 */
@Service
@EnableConfigurationProperties(ReferenceRefreshProperties.class)
public class ReferenceRefreshService {

    private static final Logger log = LoggerFactory.getLogger(ReferenceRefreshService.class);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final ReferenceDataService data;
    private final ReferenceSource source;
    private final ReferenceRefreshProperties properties;
    private final Clock clock;

    ReferenceRefreshService(ReferenceDataService data, ReferenceSource source, ReferenceRefreshProperties properties,
            Clock clock) {
        this.data = data;
        this.source = source;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(cron = "${meno.platform.reference-refresh.cron:0 0 3 * * SUN}", zone = "Asia/Kolkata")
    public void refresh() {
        for (Map.Entry<String, String> entry : properties.urls().entrySet()) {
            if (entry.getValue() == null || entry.getValue().isBlank()) {
                continue;
            }
            String code = entry.getKey().toUpperCase(Locale.ROOT);
            try {
                URI url = URI.create(entry.getValue().trim());
                // The reference tables accept writes only in the platform scope (RLS).
                TenantContext.callAsPlatform(null, () -> {
                    try {
                        refresh(code, url);
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                    return null;
                });
            } catch (RuntimeException e) {
                log.warn("Reference list {} was not refreshed: {}", code, e.getMessage());
            }
        }
    }

    private void refresh(String code, URI url) throws IOException {
        ReferenceSource.Fetched fetched = source.fetch(url, properties.maxBytes());
        try {
            if (hash(fetched).equals(data.lastLoadedHash(code))) {
                log.info("Reference list {} is unchanged at its source", code);
                return;
            }
            LocalDate today = LocalDate.now(clock.withZone(INDIA));
            LocalDate dated = fetched.modified() == null ? today : LocalDate.ofInstant(fetched.modified(), INDIA);
            String path = url.getPath();
            try (InputStream in = Files.newInputStream(fetched.file())) {
                data.loadScheduled(code, new ReferenceDataService.Upload(path, Files.size(fetched.file()), in),
                        dated.isAfter(today) ? today : dated);
            }
        } finally {
            Files.deleteIfExists(fetched.file());
        }
    }

    private static String hash(ReferenceSource.Fetched fetched) throws IOException {
        try (InputStream in = new DigestInputStream(Files.newInputStream(fetched.file()),
                MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(java.io.OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
