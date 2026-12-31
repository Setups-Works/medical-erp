package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.PrintDocumentType;
import com.setupsworks.marunthagam.modules.sales.domain.PrintField;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** What can be printed and the fields each document offers. */
public interface PrintReferenceRepository extends Repository<PrintDocumentType, String> {

    @Query("select t from PrintDocumentType t order by t.sortOrder")
    List<PrintDocumentType> findDocTypes();

    boolean existsByCode(String code);

    @Query("select f from PrintField f order by f.docType, f.sortOrder")
    List<PrintField> findFields();

    @Query("select f from PrintField f where f.docType = :docType order by f.sortOrder")
    List<PrintField> findFields(@Param("docType") String docType);
}
