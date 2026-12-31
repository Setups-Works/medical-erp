package com.setupsworks.marunthagam.modules.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Whose account it is and where, with only the last four digits of its number. */
@Embeddable
public record BankDetails(@Column(name = "holder_name", nullable = false) String holderName,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(nullable = false, length = 11) String ifsc,
        @Column(name = "bank_name", nullable = false) String bankName,
        @Column(name = "branch_name", nullable = false) String branchName,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "account_last4", nullable = false, length = 4) String last4) {

    public BankDetails withHolder(String holder) {
        return new BankDetails(holder, ifsc, bankName, branchName, last4);
    }
}
