package com.setupsworks.marunthagam.modules.compliance.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAttachment;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLinkRemoval;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionAttachmentResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionBillingLineResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionDetailResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionLineResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionRemovedLinkResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PrescriptionSummaryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.UploadedAttachmentResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.PrescriptionAttachmentRepository;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only. The service opens the sealed name and address and passes them in, after it logged who reads them. */
@Mapper
public interface PrescriptionMapper {

    @Mapping(target = "schedule", source = "prescription.scheduleCode")
    PrescriptionSummaryResponse toSummary(Prescription prescription, long attachments);

    @Mapping(target = "schedule", source = "prescription.scheduleCode")
    @Mapping(target = "patientName", source = "name")
    @Mapping(target = "patientAddress", source = "address")
    PrescriptionDetailResponse toDetail(Prescription prescription, String name, String address,
            List<PrescriptionLineResponse> lines, List<PrescriptionAttachmentResponse> attachments);

    PrescriptionLineResponse toLine(PrescriptionLine line);

    PrescriptionBillingLineResponse toBillingLine(PrescriptionLine line);

    PrescriptionAttachmentResponse toAttachment(PrescriptionAttachmentRepository.Facts attachment);

    UploadedAttachmentResponse toUploaded(PrescriptionAttachment attachment);

    @Mapping(target = "docNo", source = "removal.invoiceNumber")
    PrescriptionRemovedLinkResponse toRemovedLink(PrescriptionLinkRemoval removal, String removedByName);
}
