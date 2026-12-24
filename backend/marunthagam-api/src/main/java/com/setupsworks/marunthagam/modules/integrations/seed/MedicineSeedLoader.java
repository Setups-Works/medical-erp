package com.setupsworks.marunthagam.modules.integrations.seed;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;

import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Loads the seed CSV into {@code ref_medicine_seed} at start-up (CAT-10), only when the provider is {@code seed}, a file
 * is configured and the table is still empty (a second start never reloads or duplicates). A missing or unreadable file
 * is logged and the list stays empty: the Add medicine form then says "reference unavailable" and works by hand.
 */
class MedicineSeedLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MedicineSeedLoader.class);

    private final JdbcTemplate jdbc;
    private final MedicineSeedProperties properties;
    private final Clock clock;

    MedicineSeedLoader(JdbcTemplate jdbc, MedicineSeedProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (properties.file() == null || properties.file().isBlank()) {
            log.warn("Medicine provider is 'seed' but meno.integrations.medicine.seed.file is not set: the list stays empty");
            return;
        }
        TenantContext.runAsSystem(this::load); // a system load, before any tenant: RLS writes are for the system only
    }

    private void load() {
        Long existing = jdbc.queryForObject("select count(*) from ref_medicine_seed", Long.class);
        if (existing != null && existing > 0) {
            log.info("Medicine seed already loaded ({} rows); not reloading", existing);
            return;
        }
        MedicineSeedParser.Result result;
        try (Reader reader = Files.newBufferedReader(Path.of(properties.file()), StandardCharsets.UTF_8)) {
            result = MedicineSeedParser.parse(reader);
        } catch (IOException | RuntimeException e) {
            log.warn("Medicine seed file could not be read ({}): the list stays empty", e.getClass().getSimpleName());
            return;
        }
        Timestamp now = Timestamp.from(clock.instant());
        List<MedicineSeedParser.Row> rows = result.rows();
        for (int from = 0; from < rows.size(); from += properties.batchSize()) {
            List<MedicineSeedParser.Row> batch = rows.subList(from, Math.min(rows.size(), from + properties.batchSize()));
            jdbc.batchUpdate("""
                    insert into ref_medicine_seed (id, name, composition, dosage_form, manufacturer, pack_type,
                                                   pack_quantity, packaging, mrp, data_source, loaded_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing""", batch, batch.size(),
                    (ps, r) -> {
                        ps.setString(1, r.id());
                        ps.setString(2, r.name());
                        ps.setString(3, r.composition());
                        ps.setString(4, r.dosageForm());
                        ps.setString(5, r.manufacturer());
                        ps.setString(6, r.packType());
                        ps.setBigDecimal(7, r.packQuantity());
                        ps.setString(8, r.packaging());
                        ps.setBigDecimal(9, r.mrp());
                        ps.setString(10, properties.dataSource());
                        ps.setTimestamp(11, now);
                    });
        }
        log.info("Medicine seed loaded: {} rows from source '{}', {} skipped", rows.size(), properties.dataSource(),
                result.skipped());
    }
}
