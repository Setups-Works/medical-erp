package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.Inward;
import com.setupsworks.marunthagam.modules.taxation.domain.Outward;
import com.setupsworks.marunthagam.modules.taxation.mapper.GstReturnMapper;
import com.setupsworks.marunthagam.modules.taxation.repository.GstReturnRepository;

import org.springframework.stereotype.Component;

/** The tax lines of posted documents that every GST return and register is worked out from. */
@Component
class GstReturnReader {

    private final GstReturnRepository lines;
    private final GstReturnMapper mapper;

    GstReturnReader(GstReturnRepository lines, GstReturnMapper mapper) {
        this.lines = lines;
        this.mapper = mapper;
    }

    List<Outward> outward(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return lines.outward(tenantId, companyId, from, to).stream().map(mapper::toOutward).toList();
    }

    List<Inward> inward(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return lines.inward(tenantId, companyId, from, to).stream().map(mapper::toInward).toList();
    }

    List<GstReturnRepository.SeriesLine> series(UUID tenantId, UUID companyId, LocalDate from, LocalDate to) {
        return lines.series(tenantId, companyId, from, to);
    }
}
