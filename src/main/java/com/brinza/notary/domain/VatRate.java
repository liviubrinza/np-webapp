package com.brinza.notary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/** VAT rate on the net notary fee, valid for acts dated on or after {@code effectiveFrom}. */
@Entity
@Table(name = "vat_rates")
public class VatRate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "effective_from", nullable = false, unique = true)
    private LocalDate effectiveFrom;

    @Column(name = "rate_percent", nullable = false)
    private BigDecimal ratePercent;

    protected VatRate() {
    }

    public VatRate(LocalDate effectiveFrom, BigDecimal ratePercent) {
        this.effectiveFrom = effectiveFrom;
        this.ratePercent = ratePercent;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public BigDecimal getRatePercent() {
        return ratePercent;
    }
}
