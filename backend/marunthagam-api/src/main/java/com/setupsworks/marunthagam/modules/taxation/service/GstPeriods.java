package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;

import io.swagger.v3.oas.annotations.media.Schema;

/** The month and company (GSTIN) a return is prepared for. */
@Component
public class GstPeriods {

    @Schema(name = "GstCompany")
    public record Company(UUID id, String name, String gstin) {
    }

    private final CompanyDirectory companies;

    GstPeriods(CompanyDirectory companies) {
        this.companies = companies;
    }

    static YearMonth month(String period) {
        try {
            return YearMonth.parse(period);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TAXATION_PERIOD_INVALID", "Choose a month.")
                    .setProperty("field", "period");
        }
    }

    List<Company> options() {
        return companies.registrations().stream().map(c -> new Company(c.id(),
                c.tradeName() == null || c.tradeName().isBlank() ? c.legalName() : c.tradeName(), c.gstin())).toList();
    }

    /** The chosen company, or the primary one. */
    CompanyDirectory.CompanyRegistration company(UUID companyId) {
        return companies.registrations().stream().filter(c -> companyId == null || c.id().equals(companyId))
                .findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "TAXATION_COMPANY_NOT_FOUND",
                        "We couldn’t find that company."));
    }
}
