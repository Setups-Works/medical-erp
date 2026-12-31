package com.setupsworks.marunthagam.common.persistence;

import org.springframework.data.domain.PageRequest;

/** Page numbers from a query string. */
public final class Paging {

    private Paging() {
    }

    /** A page number so high that page * size would wrap is past the end anyway: it is simply an empty page. */
    public static PageRequest at(int page, int size) {
        return PageRequest.of(Math.min(page, Integer.MAX_VALUE / size - 1), size);
    }
}
