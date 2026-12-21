package com.brinza.notary.repository;

import com.brinza.notary.domain.VatRate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VatRateRepository extends JpaRepository<VatRate, Long> {

    List<VatRate> findAllByOrderByEffectiveFromAsc();
}
