package com.setupsworks.marunthagam.modules.sales.dto.request;

/** The patterns and messages the requests of the document masters share. */
final class DocumentMasterText {

    static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    static final String CODE_MESSAGE = "Use 1 to 10 letters or digits.";
    static final String MOBILE_MESSAGE = "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.";
    static final String COMMISSION_MESSAGE = "Enter a percent from 0 to 100, with up to 2 decimals.";

    private DocumentMasterText() {
    }
}
