package com.setupsworks.marunthagam.modules.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A starting layout the platform offers; a business gets its own copy. Only migrations write it. */
@Entity
@Immutable
@Table(name = "system_cheque_format")
public class SystemChequeFormat {

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    @Embedded
    private ChequeLayout layout;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected SystemChequeFormat() {
    }

    public String getName() {
        return name;
    }

    public ChequeLayout getLayout() {
        return layout;
    }
}
