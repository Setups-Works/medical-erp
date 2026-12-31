package com.setupsworks.marunthagam.modules.subscription.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.subscription.service.LicenseCertificateService;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseStatusService;

import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "License")
@RestController
@RequestMapping(path = "/api/v1/license", produces = MediaType.APPLICATION_JSON_VALUE)
class LicenseLifecycleController {

    private final LicenseStatusService status;
    private final LicenseCertificateService certificates;

    LicenseLifecycleController(LicenseStatusService status, LicenseCertificateService certificates) {
        this.status = status;
        this.certificates = certificates;
    }

    @GetMapping("/status")
    LicenseStatusService.Status getLicenseStatus() {
        return status.status();
    }

    @GetMapping("/certificate")
    LicenseCertificateService.Certificate getLicenseCertificate() {
        return certificates.issue();
    }
}
