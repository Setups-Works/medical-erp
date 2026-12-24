package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSearchQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSearchQueries.Hit;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Type-ahead medicine search for pickers and the counter ({@code catalog.item.view}). Read only. */
@Service
public class ItemSearchService {

    private final ItemSearchQueries queries;
    private final PermissionChecker permissions;

    ItemSearchService(ItemSearchQueries queries, PermissionChecker permissions) {
        this.queries = queries;
        this.permissions = permissions;
    }

    public record ItemHits(List<Hit> items) {
    }

    @Transactional(readOnly = true)
    public ItemHits search(String q, int limit) {
        permissions.require(ItemListService.VIEW);
        String text = ItemListService.searchText(q);
        if (text == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SEARCH_TOO_SHORT",
                    "Type at least 2 letters to search.");
        }
        return new ItemHits(queries.search(TenantContext.requireTenantId(), text, limit));
    }
}
