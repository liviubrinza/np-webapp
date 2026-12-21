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

import java.math.BigDecimal;

/**
 * One bracket of a {@link FeeGrid}, covering bases in (lowerBound, upperBound] - a null upper
 * bound means "and above". Fee = fixedAmount + percentage% of (base - lowerBound). The fixed amount
 * is stored as published, not derived, because official grids aren't always continuous.
 */
@Entity
@Table(name = "fee_grid_brackets")
public class FeeGridBracket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "grid_id", nullable = false)
    private FeeGrid grid;

    @Column(name = "lower_bound", nullable = false)
    private BigDecimal lowerBound;

    @Column(name = "upper_bound")
    private BigDecimal upperBound;

    @Column(name = "fixed_amount", nullable = false)
    private BigDecimal fixedAmount;

    @Column(name = "percentage", nullable = false)
    private BigDecimal percentage;

    protected FeeGridBracket() {
    }

    public FeeGridBracket(BigDecimal lowerBound, BigDecimal upperBound, BigDecimal fixedAmount, BigDecimal percentage) {
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
        this.fixedAmount = fixedAmount;
        this.percentage = percentage;
    }

    void setGrid(FeeGrid grid) {
        this.grid = grid;
    }

    public BigDecimal getLowerBound() {
        return lowerBound;
    }

    public BigDecimal getUpperBound() {
        return upperBound;
    }

    public BigDecimal getFixedAmount() {
        return fixedAmount;
    }

    public BigDecimal getPercentage() {
        return percentage;
    }
}
