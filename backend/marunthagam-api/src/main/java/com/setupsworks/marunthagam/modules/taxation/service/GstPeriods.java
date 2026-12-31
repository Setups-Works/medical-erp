package com.setupsworks.marunthagam.modules.taxation.service;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.taxation.dto.response.GstCompanyResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;

import org.springframework.stereotype.Component;

/** The month and company (GSTIN) a return is prepared for. */
@Component
public class GstPeriods {

    private final CompanyDirectory companies;

    GstPeriods(CompanyDirectory companies) {
        this.companies = companies;
    }

    static YearMonth month(String period) {
        try {
            return YearMonth.parse(period);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "TAXATION_PERIOD_INVALID", "Choose a month.")
                    .setProperty("field", "period");
        }
    }

    List<GstCompanyResponse> options() {
        return companies.registrations().stream().map(c -> new GstCompanyResponse(c.id(),
                c.tradeName() == null || c.tradeName().isBlank() ? c.legalName() : c.tradeName(), c.gstin())).toList();
    }

    /** The chosen company, or the primary one. */
    CompanyDirectory.CompanyRegistration company(UUID companyId) {
        return companies.registrations().stream().filter(c -> companyId == null || c.id().equals(companyId))
                .findFirst().orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "TAXATION_COMPANY_NOT_FOUND",
                        "We couldn’t find that company."));
    }
}
