package com.brinza.notary.repository;

import com.brinza.notary.domain.AuthenticNumberCounter;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AuthenticNumberCounterRepository extends JpaRepository<AuthenticNumberCounter, Long> {

    Optional<AuthenticNumberCounter> findByDocumentTypeIdAndYear(Long documentTypeId, int year);

    List<AuthenticNumberCounter> findAllByYear(int year);
}
