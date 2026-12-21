package com.brinza.notary.repository;

import com.brinza.notary.domain.FixedFeeAct;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FixedFeeActRepository extends JpaRepository<FixedFeeAct, Long> {

    List<FixedFeeAct> findAllByOrderByNameAsc();

    Optional<FixedFeeAct> findByName(String name);
}
