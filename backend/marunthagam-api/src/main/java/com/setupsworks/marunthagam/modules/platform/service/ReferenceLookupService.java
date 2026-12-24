package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory;
import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory.IfscLookupException;
import com.setupsworks.marunthagam.modules.integrations.api.PincodeDirectory;
import com.setupsworks.marunthagam.modules.integrations.api.PincodeDirectory.PincodeLookupException;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup;
import com.setupsworks.marunthagam.modules.platform.domain.IfscFile;
import com.setupsworks.marunthagam.modules.platform.domain.PincodeFile;
import com.setupsworks.marunthagam.modules.platform.repository.ReferenceRows;

import org.springframework.stereotype.Service;

/**
 * PIN code and IFSC lookups (PLT-22). Both come from Marunthagam's own list first; a code the list doesn't have (or a list
 * not loaded yet) is asked of the online directory (PIN: ADR-0021, IFSC: ADR-0027), mapped by the same rules as a file
 * row and kept in memory for a day. The directory being down is the same as "unknown": the form lets the user type the
 * details.
 */
@Service
class ReferenceLookupService implements ReferenceLookup {

    private static final Duration KEEP = Duration.ofDays(1);
    private static final int MAX_CACHED = 5_000;

    private final ReferenceRows rows;
    private final PincodeDirectory directory;
    private final IfscDirectory ifscDirectory;
    private final Clock clock;
    private final Answers<Pincode> onlinePins = new Answers<>();
    private final Answers<Ifsc> onlineIfsc = new Answers<>();

    ReferenceLookupService(ReferenceRows rows, PincodeDirectory directory, IfscDirectory ifscDirectory, Clock clock) {
        this.rows = rows;
        this.directory = directory;
        this.ifscDirectory = ifscDirectory;
        this.clock = clock;
    }

    // Not @Transactional: the online call must not hold a database connection while the directory answers.
    @Override
    public Optional<Pincode> pincode(String pincode) {
        if (pincode == null) {
            return Optional.empty();
        }
        String pin = pincode.trim();
        Optional<Pincode> own = rows.pincode(pin);
        return own.isPresent() ? own : onlinePin(pin);
    }

    // Not @Transactional, for the same reason.
    @Override
    public Optional<Ifsc> ifsc(String ifsc) {
        if (ifsc == null) {
            return Optional.empty();
        }
        String code = ifsc.trim().toUpperCase(Locale.ROOT);
        if (!IfscFile.isIfsc(code)) {
            return Optional.empty(); // never send a malformed code out
        }
        Optional<Ifsc> own = rows.ifsc(code);
        return own.isPresent() ? own : onlineIfsc(code);
    }

    private Optional<Ifsc> onlineIfsc(String code) {
        Instant now = clock.instant();
        Optional<Ifsc> known = onlineIfsc.get(code, now);
        if (known != null) {
            return known;
        }
        Optional<IfscDirectory.BankBranch> found;
        try {
            found = ifscDirectory.branch(code);
        } catch (IfscLookupException e) {
            return Optional.empty(); // not cached: the next lookup tries again
        }
        Optional<Ifsc> answer = found
                .flatMap(b -> IfscFile.fromDirectory(code, b.bank(), b.branch(), b.address(), b.city(), b.district(),
                        b.state()))
                .map(r -> new Ifsc(r.ifsc(), r.bank(), r.branch(), r.address(), r.city(), r.district(), r.state()));
        onlineIfsc.put(code, answer, now);
        return answer;
    }

    private Optional<Pincode> onlinePin(String pin) {
        Instant now = clock.instant();
        Optional<Pincode> known = onlinePins.get(pin, now);
        if (known != null) {
            return known;
        }
        List<PincodeDirectory.PostOffice> offices;
        try {
            offices = directory.postOffices(pin);
        } catch (PincodeLookupException e) {
            return Optional.empty(); // not cached: the next lookup tries again
        }
        Optional<Pincode> answer = PincodeFile.fromOffices(pin,
                        offices.stream().map(o -> new PincodeFile.Office(o.name(), o.district(), o.state())).toList(),
                        rows.stateCodesByName())
                .map(r -> new Pincode(r.pincode(), r.stateCode(), r.district(), r.localities()));
        onlinePins.put(pin, answer, now);
        return answer;
    }

    /** Code → answer (empty = the directory doesn't know it). Access-ordered: the least recently used goes first. */
    private static final class Answers<T> {

        private record Cached<T>(Optional<T> answer, Instant until) {
        }

        private final Map<String, Cached<T>> byCode = new LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Cached<T>> eldest) {
                return size() > MAX_CACHED;
            }
        };

        /** Null when nothing fresh is kept for this code. */
        synchronized Optional<T> get(String code, Instant now) {
            Cached<T> hit = byCode.get(code);
            return hit != null && hit.until().isAfter(now) ? hit.answer() : null;
        }

        synchronized void put(String code, Optional<T> answer, Instant now) {
            byCode.put(code, new Cached<>(answer, now.plus(KEEP)));
        }
    }
}
