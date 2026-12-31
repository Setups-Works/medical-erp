package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** A sale this prescription was linked to by mistake, newest first. */
@Schema(name = "PrescriptionRemovedLink")
public record PrescriptionRemovedLinkResponse(String docNo, String reason, Instant removedAt, String removedByName) {
}
