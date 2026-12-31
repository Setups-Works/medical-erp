package com.setupsworks.marunthagam.modules.accounting.mapper;

import com.setupsworks.marunthagam.modules.accounting.domain.JournalEntry;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.NarrationTemplate;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalOptionsResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalSummaryResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.NarrationTemplateResponse;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface JournalMapper {

    @Mapping(target = "amount", qualifiedByName = "twoDecimals")
    JournalSummaryResponse toSummary(JournalEntry entry, String branchName);

    @Mapping(target = "debit", expression = "java(AmountText.debit(line.getSide(), line.getAmount()))")
    @Mapping(target = "credit", expression = "java(AmountText.credit(line.getSide(), line.getAmount()))")
    JournalResponse.Line toLine(VoucherEntryRepository.Line line);

    JournalOptionsResponse.Ledger toLedger(LedgerAccount ledger, boolean money);

    JournalOptionsResponse.Branch toBranch(BranchSummary branch);

    NarrationTemplateResponse toTemplate(NarrationTemplate template);
}
