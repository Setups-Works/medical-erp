package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * The words behind the codes a document keeps (its reason, claim type or settlement). An option the shop no longer
 * offers still has its name here, so an old document stays readable; new values are checked with {@code LookupLists}.
 */
public interface ReturnLabelRepository extends Repository<ReturnPlace, UUID> {

    interface Label {

        String getCode();

        String getLabel();
    }

    @Query(nativeQuery = true, value = "select code, label from lookup_option where list_code = :list")
    List<Label> findByList(@Param("list") String list);

    default Map<String, String> of(String list) {
        return findByList(list).stream().collect(Collectors.toMap(Label::getCode, Label::getLabel));
    }
}
