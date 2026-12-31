package com.setupsworks.marunthagam.modules.payment.mapper;

import com.setupsworks.marunthagam.modules.payment.domain.ChequeBook;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeFormat;
import com.setupsworks.marunthagam.modules.payment.domain.ChequeLeaf;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeBookResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeFormatResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.ChequeLeafResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Cheque layouts, books and leaves. Of the bank account only its bank and last four digits go out. */
@Mapper(uses = AmountText.class)
public interface ChequeMapper {

    /** How many leaves of a book have each status, and the next one to write (null when none is left). */
    record Leaves(long unused, long issued, long cleared, long cancelled, long voided, String nextLeaf) {
    }

    /** Measures are kept with two decimals, so their text has two as well. */
    @Mapping(target = ".", source = "layout")
    ChequeFormatResponse toResponse(ChequeFormat format);

    @Mapping(target = "bankAccountId", source = "book.bankAccount.id")
    @Mapping(target = "bankName", source = "book.bankAccount.details.bankName")
    @Mapping(target = "accountLast4", source = "book.bankAccount.details.last4")
    @Mapping(target = "formatId", source = "book.format.id")
    @Mapping(target = "formatName", source = "book.format.name")
    @Mapping(target = "fromNo", source = "book.firstNumber")
    @Mapping(target = "toNo", source = "book.lastNumber")
    @Mapping(target = "leaves", source = "book.leafCount")
    ChequeBookResponse toResponse(ChequeBook book, Leaves counts);

    @Mapping(target = "bookId", source = "book.id")
    @Mapping(target = "bankName", source = "book.bankAccount.details.bankName")
    @Mapping(target = "accountLast4", source = "book.bankAccount.details.last4")
    @Mapping(target = "amount", qualifiedByName = "twoDecimals")
    ChequeLeafResponse toResponse(ChequeLeaf leaf);
}
