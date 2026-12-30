package com.brinza.notary.repository;

import com.brinza.notary.domain.AuthenticDocumentType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuthenticDocumentTypeRepository extends JpaRepository<AuthenticDocumentType, Long> {

    List<AuthenticDocumentType> findAllByOrderByNameAsc();

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);
}
