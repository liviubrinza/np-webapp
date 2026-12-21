package com.brinza.notary.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** An act type's fee brackets and minimum fee, valid for acts dated on or after {@code effectiveFrom}. */
@Entity
@Table(name = "fee_grids")
public class FeeGrid {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "act_type_id", nullable = false)
    private ActType actType;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "minimum_fee", nullable = false)
    private BigDecimal minimumFee;

    @OneToMany(mappedBy = "grid", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lowerBound")
    private List<FeeGridBracket> brackets = new ArrayList<>();

    protected FeeGrid() {
    }

    public FeeGrid(LocalDate effectiveFrom, BigDecimal minimumFee) {
        this.effectiveFrom = effectiveFrom;
        this.minimumFee = minimumFee;
    }

    public void replaceBrackets(List<FeeGridBracket> newBrackets) {
        brackets.clear();
        newBrackets.forEach(bracket -> {
            bracket.setGrid(this);
            brackets.add(bracket);
        });
    }

    public Long getId() {
        return id;
    }

    void setActType(ActType actType) {
        this.actType = actType;
    }

    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }

    public void setEffectiveFrom(LocalDate effectiveFrom) {
        this.effectiveFrom = effectiveFrom;
    }

    public BigDecimal getMinimumFee() {
        return minimumFee;
    }

    public void setMinimumFee(BigDecimal minimumFee) {
        this.minimumFee = minimumFee;
    }

    public List<FeeGridBracket> getBrackets() {
        return brackets;
    }
}
