package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;

import org.springframework.data.jpa.domain.Specification;

/** What Spring Data has no method for: work on many medicines in one transaction. */
public interface ItemBatches {

    /** Some of the matching medicines in the specification's order, without counting them all. */
    List<Item> findRange(Specification<Item> which, int offset, int limit);

    /**
     * The matching medicines, locked until the transaction ends. One statement selects and locks, so a medicine someone
     * changed meanwhile is matched again as it is now.
     */
    List<Item> findAllForUpdate(Specification<Item> which);

    /** Lets go of a saved medicine, so adding thousands in one transaction doesn't check all earlier ones each time. */
    void detach(Item item);
}
