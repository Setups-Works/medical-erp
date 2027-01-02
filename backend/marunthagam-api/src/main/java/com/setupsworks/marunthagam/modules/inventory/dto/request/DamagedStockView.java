package com.setupsworks.marunthagam.modules.inventory.dto.request;

/** Which damaged batches the bucket lists: all of them, or only those with damaged stock not yet claimed. */
public enum DamagedStockView {
    ALL,
    UNCLAIMED
}
