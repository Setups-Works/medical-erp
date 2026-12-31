package com.setupsworks.marunthagam.modules.payment.mapper;

import com.setupsworks.marunthagam.modules.payment.domain.BankAccount;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierBankAccount;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierBankChange;
import com.setupsworks.marunthagam.modules.payment.dto.response.BankAccountResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierBankAccountResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierBankChangeResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** The business's own accounts and suppliers' accounts. The sealed number has no way out through here. */
@Mapper
public interface BankAccountMapper {

    @Mapping(target = ".", source = "details")
    @Mapping(target = "accountLast4", source = "details.last4")
    BankAccountResponse toResponse(BankAccount account);

    @Mapping(target = ".", source = "details")
    @Mapping(target = "accountLast4", source = "details.last4")
    SupplierBankAccountResponse toResponse(SupplierBankAccount account);

    @Mapping(target = ".", source = "change.details")
    @Mapping(target = "accountLast4", source = "change.details.last4")
    SupplierBankChangeResponse toResponse(SupplierBankChange change, boolean mine);
}
