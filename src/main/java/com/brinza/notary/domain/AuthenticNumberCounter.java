package com.brinza.notary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Next free authentic number of one document type in one calendar year. */
@Entity
@Table(name = "authentic_number_counters")
public class AuthenticNumberCounter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_type_id", nullable = false)
    private AuthenticDocumentType documentType;

    @Column(name = "counter_year", nullable = false)
    private int year;

    @Column(name = "next_number", nullable = false)
    private int nextNumber;

    protected AuthenticNumberCounter() {
    }

    public AuthenticNumberCounter(AuthenticDocumentType documentType, int year) {
        this.documentType = documentType;
        this.year = year;
        this.nextNumber = 1;
    }

    public Long getId() {
        return id;
    }

    public AuthenticDocumentType getDocumentType() {
        return documentType;
    }

    public int getYear() {
        return year;
    }

    public int getNextNumber() {
        return nextNumber;
    }

    public void increment() {
        nextNumber++;
    }
}
