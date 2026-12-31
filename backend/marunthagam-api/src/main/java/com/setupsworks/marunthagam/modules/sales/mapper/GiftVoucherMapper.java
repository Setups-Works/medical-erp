package com.setupsworks.marunthagam.modules.sales.mapper;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.GiftVoucher;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherEntryResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherReminderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.GiftVoucherResponse;
import com.setupsworks.marunthagam.modules.sales.repository.GiftVoucherRepository.EntryRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface GiftVoucherMapper {

    /** {@code code}: null unless the reader may see it. */
    @Mapping(target = "id", source = "v.id")
    @Mapping(target = "code", source = "code")
    @Mapping(target = "value", source = "v.faceValue", qualifiedByName = "amount")
    @Mapping(target = "balance", source = "v.balance", qualifiedByName = "amount")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "fromReturn", expression = "java(v.getCreditNoteId() != null)")
    @Mapping(target = "entries", source = "rows")
    GiftVoucherResponse toResponse(GiftVoucher v, String code, String state, List<EntryRow> rows);

    @Mapping(target = "amount", source = "amount", qualifiedByName = "amount")
    @Mapping(target = "balanceAfter", source = "balanceAfter", qualifiedByName = "amount")
    GiftVoucherEntryResponse toEntry(EntryRow row);

    @Mapping(target = "balance", source = "balance", qualifiedByName = "amount")
    GiftVoucherReminderResponse toReminder(GiftVoucher v);
}
