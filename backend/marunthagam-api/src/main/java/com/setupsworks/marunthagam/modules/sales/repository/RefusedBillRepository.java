package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.RefusedBill;

import org.springframework.data.jpa.repository.JpaRepository;

public interface RefusedBillRepository extends JpaRepository<RefusedBill, UUID> {
}
