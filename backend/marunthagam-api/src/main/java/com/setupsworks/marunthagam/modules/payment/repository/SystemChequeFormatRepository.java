package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.payment.domain.SystemChequeFormat;

import org.springframework.data.repository.Repository;

/** The platform's starting layouts: read only. */
public interface SystemChequeFormatRepository extends Repository<SystemChequeFormat, String> {

    List<SystemChequeFormat> findAllByOrderBySortOrder();
}
