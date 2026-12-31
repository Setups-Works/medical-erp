package com.setupsworks.marunthagam.modules.accounting.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A kind of document the books post, such as a sale. Only migrations write it. */
@Entity
@Immutable
@Table(name = "posting_event")
public class PostingEvent {

    @Id
    @Column(name = "event_code")
    private String code;

    @Column(nullable = false)
    private String label;

    private String note;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected PostingEvent() {
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getNote() {
        return note;
    }
}
