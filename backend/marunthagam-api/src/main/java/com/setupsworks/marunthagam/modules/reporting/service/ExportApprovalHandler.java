package com.setupsworks.marunthagam.modules.reporting.service;

import com.setupsworks.marunthagam.modules.approval.api.ApprovalHandler;

import org.springframework.stereotype.Component;

/** The approval inbox's decisions on restricted exports (SEC-11): approving lets the person who asked run it (they run it themselves, with their own permissions); refusing ends it. */
@Component
class ExportApprovalHandler implements ApprovalHandler {

    private final ExportCentreService service;

    ExportApprovalHandler(ExportCentreService service) {
        this.service = service;
    }

    @Override
    public String type() {
        return ExportCentreService.APPROVAL_TYPE;
    }

    @Override
    public void approved(Request request) {
        service.decided(request.entityId(), "APPROVED");
    }

    @Override
    public void rejected(Request request) {
        service.decided(request.entityId(), "REJECTED");
    }

    @Override
    public void cancelled(Request request) {
        service.decided(request.entityId(), "CANCELLED");
    }
}
