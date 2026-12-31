package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.domain.PostingEvent;

import org.springframework.data.repository.Repository;

/** The documents the books post: read only. */
public interface PostingEventRepository extends Repository<PostingEvent, String> {

    List<PostingEvent> findAllByOrderBySortOrder();
}
