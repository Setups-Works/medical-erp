package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.domain.DeliveryVehicleKind;

import org.springframework.data.repository.Repository;

public interface DeliveryVehicleKindRepository extends Repository<DeliveryVehicleKind, String> {

    List<DeliveryVehicleKind> findAllByOrderBySortOrder();

    boolean existsByCode(String code);
}
