package com.setupsworks.marunthagam.modules.compliance.mapper;

import com.setupsworks.marunthagam.modules.compliance.dto.response.DeletionRequestResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.RetentionPolicyResponse;
import com.setupsworks.marunthagam.modules.compliance.repository.DataDeletionRequestRepository;
import com.setupsworks.marunthagam.modules.compliance.repository.RetentionPolicyRepository;

import org.mapstruct.Mapper;

@Mapper
public interface RetentionMapper {

    RetentionPolicyResponse toPolicy(RetentionPolicyRepository.PolicyRow row);

    DeletionRequestResponse toRequest(DataDeletionRequestRepository.RequestRow row);
}
