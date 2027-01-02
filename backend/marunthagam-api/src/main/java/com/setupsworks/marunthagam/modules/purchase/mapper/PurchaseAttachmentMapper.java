package com.setupsworks.marunthagam.modules.purchase.mapper;

import com.setupsworks.marunthagam.modules.files.api.Attachments.Attached;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseAttachmentResponse;

import org.mapstruct.Mapper;

@Mapper
public interface PurchaseAttachmentMapper {

    PurchaseAttachmentResponse toResponse(Attached attached);

    default StoredFileInfo same(StoredFileInfo file) {
        return file;
    }
}
