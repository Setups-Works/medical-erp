package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.InvoiceShareService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/invoice-shares", produces = MediaType.APPLICATION_JSON_VALUE)
class InvoiceShareController {

    private final InvoiceShareService service;

    InvoiceShareController(InvoiceShareService service) {
        this.service = service;
    }

    @PostMapping
    InvoiceShareService.Result shareInvoice(@Valid @RequestBody InvoiceShareService.Share body) {
        return service.share(body);
    }

    @PostMapping("/sms")
    InvoiceShareService.Result shareInvoiceBySms(@Valid @RequestBody InvoiceShareService.Share body) {
        return service.shareBySms(body);
    }

    @GetMapping("/settings")
    InvoiceShareService.Settings getInvoiceShareSettings() {
        return service.read();
    }

    @PutMapping("/settings")
    InvoiceShareService.Settings updateInvoiceShareSettings(@Valid @RequestBody InvoiceShareService.Settings body) {
        return service.save(body);
    }
}
