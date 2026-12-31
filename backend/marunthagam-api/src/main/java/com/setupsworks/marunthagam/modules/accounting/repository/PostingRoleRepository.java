package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.accounting.domain.PostingRole;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** The parts of a document that have a posting rule: read only. */
public interface PostingRoleRepository extends Repository<PostingRole, PostingRole.Key> {

    @Query("select r from PostingRole r order by r.key.event, r.sortOrder")
    List<PostingRole> findAllInOrder();

    Optional<PostingRole> findByKey(PostingRole.Key key);
}
