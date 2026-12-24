package com.setupsworks.marunthagam.modules.reporting.service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.setupsworks.marunthagam.common.export.ExportSource;

import org.springframework.stereotype.Component;

/** Every {@link ExportSource} the application has (modules register their own), by code. */
@Component
public class ExportSources {

    private final List<ExportSource> all;

    ExportSources(List<ExportSource> sources) {
        this.all = sources.stream().sorted(Comparator.comparing(ExportSource::group).thenComparing(ExportSource::label)).toList();
    }

    public List<ExportSource> all() {
        return all;
    }

    public Optional<ExportSource> find(String code) {
        return all.stream().filter(s -> s.code().equals(code)).findFirst();
    }
}
