package com.setupsworks.marunthagam.modules.compliance.mapper;

import java.time.LocalDate;
import java.util.List;

import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterEntryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RegisterSupplyResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Copies fields only: the service opens the sealed texts and works out the address and the keep-until day. */
@Mapper
public interface ScheduleRegisterMapper {

    @Mapping(target = "id", source = "prescription.id")
    @Mapping(target = "schedule", source = "prescription.scheduleCode")
    @Mapping(target = "saleNumber", source = "prescription.invoiceNumber")
    @Mapping(target = "patientName", source = "patientName")
    @Mapping(target = "patientAddress", source = "patientAddress")
    RegisterEntryResponse toEntry(Prescription prescription, String branchName, String prescriberName,
            String prescriberAddress, String patientName, String patientAddress, List<RegisterSupplyResponse> lines,
            LocalDate keepUntil);

    @Mapping(target = "quantity", source = "quantity")
    RegisterSupplyResponse toSupply(PrescriptionLine line, String quantity);
}
