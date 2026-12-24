package com.setupsworks.marunthagam.modules.platform.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The public trust centre (SEC-18, {@code /trust}). All of it is configuration, so a claim changes without a release.
 * The VAPT summary defaults to "not done": it may name a tester and a date only once a test has happened.
 */
@ConfigurationProperties("meno.platform.trust")
@io.swagger.v3.oas.annotations.media.Schema(name = "TrustCentre")
public record TrustCentreProperties(
        LocalDate reviewedOn,
        @DefaultValue("") String contactEmail,
        @DefaultValue List<Section> whitepaper,
        @DefaultValue Vapt vapt,
        @DefaultValue List<Section> dpa,
        @DefaultValue List<SubProcessor> subProcessors,
        @DefaultValue List<Answer> answers) {

    @io.swagger.v3.oas.annotations.media.Schema(name = "TrustSection")
    public record Section(String title, String text) {
    }

    /** {@code testedOn} and {@code tester} stay empty until a test has been done. */
    @io.swagger.v3.oas.annotations.media.Schema(name = "TrustVapt")
    public record Vapt(@DefaultValue("false") boolean done, LocalDate testedOn, @DefaultValue("") String tester,
            @DefaultValue("") String summary) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "TrustSubProcessor")
    public record SubProcessor(String name, String purpose, String location) {
    }

    @io.swagger.v3.oas.annotations.media.Schema(name = "TrustAnswer")
    public record Answer(String question, String answer) {
    }

    public TrustCentreProperties {
        if (vapt.done() && (vapt.testedOn() == null || vapt.tester().isBlank())) {
            throw new IllegalArgumentException("meno.platform.trust.vapt: a completed test needs tested-on and tester");
        }
    }
}
