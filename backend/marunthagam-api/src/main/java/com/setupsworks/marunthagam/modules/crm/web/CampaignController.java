package com.setupsworks.marunthagam.modules.crm.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.crm.service.CampaignService;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

@Tag(name = "CRM")
@RestController
@RequestMapping(path = "/api/v1/crm/campaigns", produces = MediaType.APPLICATION_JSON_VALUE)
class CampaignController {

    private final CampaignService service;

    CampaignController(CampaignService service) {
        this.service = service;
    }

    @GetMapping
    CampaignService.Book listCampaigns() {
        return service.list();
    }

    @PostMapping
    CampaignService.Book sendCampaign(@Valid @RequestBody CampaignService.Create body) {
        return service.send(body);
    }
}
