package com.setupsworks.marunthagam.modules.compliance.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;
import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PatientHistoryItemResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.PatientHistoryMedicineResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** The minimum a dispenser needs: never the patient's sealed name or address. */
@Mapper
public interface PatientHistoryMapper {

    @Mapping(target = "schedule", source = "prescription.scheduleCode")
    PatientHistoryItemResponse toItem(Prescription prescription, List<PatientHistoryMedicineResponse> medicines);

    PatientHistoryMedicineResponse toMedicine(PrescriptionLine line);
}
