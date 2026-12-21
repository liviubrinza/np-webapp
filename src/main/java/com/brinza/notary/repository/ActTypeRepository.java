package com.brinza.notary.repository;

import com.brinza.notary.domain.ActType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ActTypeRepository extends JpaRepository<ActType, Long> {

    List<ActType> findAllByOrderByNameAsc();

    Optional<ActType> findByName(String name);
}
