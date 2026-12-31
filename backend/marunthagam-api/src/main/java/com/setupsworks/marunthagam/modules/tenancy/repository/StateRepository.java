package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;

import com.setupsworks.marunthagam.modules.tenancy.domain.State;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StateRepository extends JpaRepository<State, String> {

    List<State> findAllByOrderBySortOrderAsc();
}
